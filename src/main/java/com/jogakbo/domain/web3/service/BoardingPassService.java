package com.jogakbo.domain.web3.service;

import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectCountry;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.repository.ProjectCountryRepository;
import com.jogakbo.domain.web3.chain.EscrowAbi;
import com.jogakbo.domain.web3.chain.EscrowRpc;
import com.jogakbo.domain.web3.chain.Web3Settings;
import com.jogakbo.domain.web3.dto.BoardingPassMetadata;
import com.jogakbo.domain.web3.dto.EscrowResponse;
import com.jogakbo.domain.web3.entity.EscrowOrder;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.exception.Web3Exception;
import com.jogakbo.domain.web3.repository.EscrowEventRepository;
import com.jogakbo.domain.web3.repository.EscrowOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.math.BigInteger;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 탑승권 NFT 의 공개 메타데이터와 안전결제 상태 응답의 탑승권 정보. 지갑 · 마켓이 로그인 없이 읽으므로
 * 금액 · 지갑 주소 같은 주문 정보는 넣지 않는다. 메타데이터의 상태는 확인된 이벤트까지 반영한 값이다.
 */
@Service @RequiredArgsConstructor
public class BoardingPassService {
    /** 예치와 같은 거래에서 발행되므로 예치 뒤의 상태에만 탑승권이 있다. */
    private static final Set<String> ISSUED = Set.of("FUNDED", "SHIPPED", "DISPUTED", "RELEASED", "REFUNDED");
    private static final String DESCRIPTION = "조각보 공동제작 안전결제 탑승권입니다. 결제를 보관하면 발행되고, 다른 지갑으로 옮길 수 없어요.";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy.MM.dd");

    private final EscrowOrderRepository orders;
    private final EscrowEventRepository events;
    private final ParticipationRepository tickets;
    private final ProjectCountryRepository countries;
    private final EscrowRpc rpc;
    private final Web3Settings settings;

    /** 상태 응답의 boardingPass. 예치 전이거나 탑승권이 없는 계약이면 null. */
    public EscrowResponse.BoardingPass issued(EscrowOrder order, String state) {
        if (!ISSUED.contains(state) || !order.getEscrowAddress().equals(settings.escrow())) return null;
        return rpc.boardingPass().map(contract -> new EscrowResponse.BoardingPass(contract,
                new BigInteger(order.getOrderId().substring(2), 16).toString(),
                rpc.tokenUri(contract, order.getOrderId()).orElse(null))).orElse(null);
    }

    @Transactional(readOnly = true)
    public BoardingPassMetadata metadata(String tokenId) {
        var order = orders.findByOrderId(orderId(tokenId)).filter(found -> ISSUED.contains(found.getState()))
                .orElseThrow(BoardingPassService::notFound);
        var ticket = tickets.findMemberIdById(order.getParticipationId())
                .flatMap(owner -> tickets.findByIdAndMemberId(order.getParticipationId(), owner))
                .orElseThrow(BoardingPassService::notFound);
        Project project = ticket.getProject();
        // 내려간 프로젝트의 이름 · 사진은 공개 경로에 싣지 않는다.
        boolean visible = project.getStatus() != ProjectStatus.TAKEN_DOWN;
        String status = label(order);
        long participationId = ticket.getId();

        var attributes = new ArrayList<BoardingPassMetadata.Attribute>();
        attributes.add(new BoardingPassMetadata.Attribute("상태", status));
        if (visible) attributes.add(new BoardingPassMetadata.Attribute("공동제작", project.getTitle()));
        attributes.add(new BoardingPassMetadata.Attribute("탑승 번호", participationId));

        List<String> images = project.getImageUrls();
        String image = visible && !images.isEmpty() ? absolute(images.getFirst())
                : BoardingPassTicket.image(new BoardingPassTicket.Data(
                        ticket.getBoardingNumber() == null ? "#" + participationId : "No." + ticket.getBoardingNumber(),
                        status, visible ? project.getTitle() : null, visible ? project.getArtist().getArtistName() : null,
                        project.getDepartedAt() == null ? null : DATE.format(project.getDepartedAt()),
                        countries.findAllByProjectIdOrderByCountryCode(project.getId()).stream()
                                .mapToLong(ProjectCountry::getParticipantCount).sum()));
        return new BoardingPassMetadata("조각보 탑승권 #" + participationId, DESCRIPTION, image, attributes);
    }

    private String label(EscrowOrder order) {
        return switch (order.getState()) {
            case "FUNDED" -> "결제 보관 중";
            case "SHIPPED" -> events.existsByOrderIdAndKind(order.getOrderId(), EscrowAbi.Kind.DELIVERED.name())
                    ? "배송 도착" : "배송 중";
            case "DISPUTED" -> "신고 확인 중";
            case "RELEASED" -> "구매확정";
            case "REFUNDED" -> "환불 완료";
            default -> throw notFound();
        };
    }

    /** tokenId 는 주문 ID(bytes32)의 10진수. 형식이 틀리면 없는 탑승권이다. */
    private static String orderId(String tokenId) {
        if (tokenId == null || !tokenId.matches("[0-9]{1,78}")) throw notFound();
        var value = new BigInteger(tokenId);
        if (value.bitLength() > 256) throw notFound();
        String hex = value.toString(16);
        return "0x" + "0".repeat(64 - hex.length()) + hex;
    }

    /** 지갑은 상대 경로를 열 수 없어 이 서버의 공개 주소를 붙인다. */
    private static String absolute(String url) {
        return url.startsWith("/") ? ServletUriComponentsBuilder.fromCurrentContextPath().toUriString() + url : url;
    }

    private static Web3Exception notFound() {
        return new Web3Exception(Web3ErrorCode.NOT_FOUND, "탑승권을 찾을 수 없어요");
    }
}
