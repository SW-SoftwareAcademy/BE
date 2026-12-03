package com.jogakbo.domain.web3.service;

import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.ParticipationWallet;
import com.jogakbo.domain.participation.entity.PaymentMethodType;
import com.jogakbo.domain.participation.repository.ParticipationWalletRepository;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.web3.chain.EscrowAbi;
import com.jogakbo.domain.web3.chain.EscrowCalls;
import com.jogakbo.domain.web3.chain.Web3Settings;
import com.jogakbo.domain.web3.circle.CircleClient;
import com.jogakbo.domain.web3.entity.EscrowOrder;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.exception.Web3Exception;
import com.jogakbo.domain.web3.repository.EscrowOrderRepository;
import com.jogakbo.global.common.ExchangeRates;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;

/** 에스크로 주문 조건(구매자 지갑 · 작가 지갑 · 금액 · 발송 기한)의 등록과 조회. */
@Service @RequiredArgsConstructor
public class EscrowOrderRegistry {
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    private final Web3Settings settings;
    private final ExchangeRates rates;
    private final ParticipationWalletRepository wallets;
    private final EscrowOrderRepository orders;

    /** 금액 조건은 결제 생성 트랜잭션에서 고정한다. 이벤트 관측 시 현재 환율로 추측하지 않는다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void open(Participation ticket, ParticipationPayment payment) {
        if (!settings.enabled() || payment.getPaymentMethodType() != PaymentMethodType.USDC) return;
        // Web3 adapter의 USD→USDC(6자리) 계약. 기존 서버 USD 환산의 반올림을 그대로 사용한다.
        quote(payment);
        if (payment.getTotalAmountUsdc() == null || orders.findByParticipationId(ticket.getId()).isPresent()) return;
        var buyer = chainWallet(ticket.getMemberId());
        var artist = chainWallet(ticket.getProject().getArtist().getMember().getId());
        var shippingDate = ticket.getProject().getExpectedShippingDate();
        if (buyer.isEmpty() || artist.isEmpty() || shippingDate == null) return;
        // 미등록 작가 주소나 기한을 시연용 상수로 대체하지 않는다.
        orders.save(snapshot(ticket, payment, buyer.get(), artist.get(), shippingDate, settings.startBlock()));
    }

    /**
     * 결제 요청 시점의 등록. 결제가 열릴 때 지갑이 없었으면 여기서 같은 규칙으로 만든다.
     * 호출자는 프로젝트 쓰기 잠금을 보유한다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public EscrowOrder prepare(Participation ticket, ParticipationPayment payment, String buyer, long fromBlock) {
        String buyerAddress = EscrowAbi.address(buyer);
        var existing = orders.findByParticipationId(ticket.getId());
        if (existing.isPresent()) {
            if (!existing.get().getBuyer().equals(buyerAddress)) {
                throw new Web3Exception(Web3ErrorCode.CONFLICT, "주문에 등록된 결제 지갑과 달라요.");
            }
            return existing.get();
        }
        var artist = chainWallet(ticket.getProject().getArtist().getMember().getId()).orElseThrow(() -> missing(
                "ARTIST_WALLET_REQUIRED", "작가가 아직 지갑을 만들지 않아 안전결제를 열 수 없어요."));
        var shippingDate = ticket.getProject().getExpectedShippingDate();
        if (shippingDate == null) {
            throw missing("SHIP_DEADLINE_REQUIRED", "예상 발송일이 없어 안전결제를 열 수 없어요.");
        }
        if (artist.equals(buyerAddress)) {
            throw new Web3Exception(Web3ErrorCode.CONFLICT, "내 공동제작은 안전결제로 결제할 수 없어요.");
        }
        quote(payment);
        if (payment.getTotalAmountUsdc() == null) {
            throw new Web3Exception(Web3ErrorCode.UNAVAILABLE, "환율을 확인하지 못했어요. 잠시 후 다시 시도해 주세요.");
        }
        return orders.save(snapshot(ticket, payment, buyerAddress, artist, shippingDate, fromBlock));
    }

    /**
     * 예상 발송일이 바뀌면 아직 체인에 보내지 않은 주문의 발송 기한을 맞춘다. 보낸 주문은 계약에 고정돼 그대로 둔다.
     * 호출자는 프로젝트 쓰기 잠금을 보유한다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void reschedule(Project project) {
        long deadline = shipDeadline(project.getExpectedShippingDate());
        orders.findByProjectId(project.getId()).stream().filter(EscrowOrder::unsent)
                .forEach(order -> order.reschedule(deadline));
    }

    /** 결제 화면과 결제 요청이 같은 값을 쓴다: 등록된 주문이 있으면 그 값, 없으면 현재 작가 지갑 · 예상 발송일. */
    @Transactional(readOnly = true)
    public Terms terms(Participation ticket) {
        var existing = orders.findByParticipationId(ticket.getId());
        if (existing.isPresent()) {
            return new Terms(existing.get().getArtist(), at(existing.get().getShipDeadline()));
        }
        var shippingDate = ticket.getProject().getExpectedShippingDate();
        return new Terms(chainWallet(ticket.getProject().getArtist().getMember().getId()).orElse(null),
                shippingDate == null ? null : at(shipDeadline(shippingDate)));
    }

    /** 내줬던 조건이 체인에 올라가지 않았으면 현재 예상 발송일로 다시 낸다. 호출자는 프로젝트 쓰기 잠금을 보유한다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void refresh(EscrowOrder order, Project project) {
        if (project.getExpectedShippingDate() != null) order.reissue(shipDeadline(project.getExpectedShippingDate()));
    }

    public Optional<String> walletOf(Long memberId) {
        return chainWallet(memberId);
    }

    public static boolean matches(EscrowCalls.ChainOrder chain, EscrowOrder order) {
        return !chain.absent() && chain.buyer().equals(order.getBuyer()) && chain.artist().equals(order.getArtist())
                && chain.amount().equals(order.amount()) && chain.shipDeadline() == order.getShipDeadline();
    }

    public static OffsetDateTime at(long epochSecond) {
        return Instant.ofEpochSecond(epochSecond).atZone(KOREA).toOffsetDateTime();
    }

    /** 발송 기한은 예상 발송일의 한국 시간 23:59:59. */
    private static long shipDeadline(LocalDate shippingDate) {
        return shippingDate.atTime(23, 59, 59).atZone(KOREA).toEpochSecond();
    }

    private void quote(ParticipationPayment payment) {
        rates.usd(payment.getTotalAmount()).filter(amount -> amount.signum() > 0).ifPresent(payment::snapshotUsdc);
    }

    private Optional<String> chainWallet(Long memberId) {
        return wallets.findByMemberId(memberId).filter(wallet -> CircleClient.BLOCKCHAIN.equals(wallet.getNetwork()))
                .map(ParticipationWallet::getAddress).map(EscrowAbi::address);
    }

    private EscrowOrder snapshot(Participation ticket, ParticipationPayment payment, String buyer, String artist,
                                 LocalDate shippingDate, long fromBlock) {
        return new EscrowOrder(ticket.getId(), ticket.getProject().getId(), buyer, artist,
                payment.getTotalAmountUsdc().movePointRight(6).toBigIntegerExact(), shipDeadline(shippingDate), fromBlock,
                settings.escrow(), settings.usdc());
    }

    private static Web3Exception missing(String reason, String message) {
        return new Web3Exception(Web3ErrorCode.CONFLICT, message, Map.of("reason", reason));
    }

    public record Terms(String artistAddress, OffsetDateTime shipDeadline) {}
}
