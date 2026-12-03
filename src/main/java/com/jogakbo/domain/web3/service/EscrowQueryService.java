package com.jogakbo.domain.web3.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.participation.entity.PaymentMethodType;
import com.jogakbo.domain.participation.repository.ParticipationPaymentRepository;
import com.jogakbo.domain.web3.chain.EscrowAbi;
import com.jogakbo.domain.web3.chain.EscrowRpc;
import com.jogakbo.domain.web3.dto.EscrowResponse;
import com.jogakbo.domain.web3.entity.EscrowOrder;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.exception.Web3Exception;
import com.jogakbo.domain.web3.repository.EscrowEventRepository;
import com.jogakbo.domain.web3.repository.EscrowOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service @RequiredArgsConstructor
public class EscrowQueryService {
    /** 승인하지 않고 떠난 챌린지는 이 시간이 지나면 처리 중에서 뺀다. */
    private static final Duration PENDING_TIMEOUT = Duration.ofMinutes(30);
    /** 챌린지 종류별로 이 상태가 확인되면 처리 중이 끝난다. */
    private static final Map<String, Set<String>> PENDING_DONE = Map.of(
            "DEPOSIT", Set.of("FUNDED", "SHIPPED", "DISPUTED", "RELEASED", "REFUNDED"),
            "CLAIM_REFUND", Set.of("REFUNDED"),
            "CONFIRM_RECEIPT", Set.of("RELEASED"),
            "DISPUTE", Set.of("DISPUTED", "RELEASED", "REFUNDED"));

    private final MemberAccess members;
    private final EscrowOrderRepository orders;
    private final EscrowEventRepository events;
    private final EscrowSyncService sync;
    private final EscrowOrderGate gate;
    private final ParticipationPaymentRepository payments;
    private final EscrowRpc rpc;
    private final BoardingPassService passes;

    public EscrowResponse get(Long memberId, long participationId) {
        members.findUser(memberId);
        gate.requireOwnTicket(memberId, participationId);
        var registered = orders.findByParticipationId(participationId);
        if (registered.isEmpty()) return unregistered(participationId);
        var initial = registered.get();
        // 같은 뱃표 번호로 다른 조건의 주문이 체인에 이미 있으면 동기화 실패(503)가 아니라 원인을 알린다.
        if ("NONE".equals(initial.getState())) {
            var chain = rpc.order(initial.getOrderId());
            if (!chain.absent()) gate.requireSameTerms(chain, initial);
        }
        // 과거 이력을 한 번에 전부 읽지 못한 경우 캐시를 현재 체인 상태로 표시하지 않는다.
        if (!sync.sync(initial.getId())) throw new Web3Exception(Web3ErrorCode.UNAVAILABLE);
        var order = orders.findByParticipationId(participationId).orElseThrow();
        var log = events.findByOrderIdOrderByBlockNumberAscLogIndexAsc(order.getOrderId());
        // 도착 시각은 확인된 DeliveryConfirmed 의 블록 시각이다(적용할 때 자동 구매확정 시각과 맞는지 확인했다).
        Long delivered = log.stream().filter(event -> EscrowAbi.Kind.DELIVERED.name().equals(event.getKind()))
                .map(event -> event.getConfirmedAt().atZone(ZoneId.systemDefault()).toEpochSecond()).findFirst().orElse(null);
        Long autoConfirm = delivered == null ? null : delivered + EscrowAbi.CONFIRM_WINDOW_SECONDS;
        var transactions = log.stream().map(event ->
                new EscrowResponse.Transaction(switch (EscrowAbi.Kind.valueOf(event.getKind())) {
                    case CREATED -> "CREATE";
                    case DEPOSITED -> "DEPOSIT";
                    case SHIPPED -> "SHIP";
                    case DELIVERED -> "DELIVER";
                    case AUTO_CONFIRMED -> "AUTO_CONFIRM";
                    case RELEASED -> "RELEASE";
                    case REFUNDED -> "REFUND";
                    case DISPUTED -> "DISPUTE";
                }, event.getTxHash(), event.getBlockNumber(),
                        event.getConfirmedAt().atZone(ZoneId.systemDefault()).toOffsetDateTime())).toList();
        String state = order.getState();
        if ("NONE".equals(state)) {
            // 등록 직후 확인 블록이 지나기 전에는 이벤트가 없다. 예치는 이벤트가 확인될 때까지 CREATED 로만 보인다.
            var chain = rpc.order(order.getOrderId());
            if (!chain.absent()) {
                gate.requireSameTerms(chain, order);
                state = "CREATED";
            }
        }
        boolean none = "NONE".equals(state);
        return new EscrowResponse(order.getOrderId(), state, none ? null : order.getAmountUnits(),
                none ? null : EscrowOrderRegistry.at(order.getShipDeadline()),
                delivered == null ? null : EscrowOrderRegistry.at(delivered),
                autoConfirm == null ? null : EscrowOrderRegistry.at(autoConfirm), pending(order, state), transactions,
                nextActions(participationId, order, state, autoConfirm), passes.issued(order, state));
    }

    /** 결제 조건이 아직 등록되지 않은 USDC 뱃표: 체인에 주문이 없음을 확인하고 NONE 으로 알린다. */
    private EscrowResponse unregistered(long participationId) {
        var payment = payments.findByParticipationId(participationId)
                .filter(found -> found.getPaymentMethodType() == PaymentMethodType.USDC)
                .orElseThrow(() -> new Web3Exception(Web3ErrorCode.NOT_FOUND));
        rpc.confirmedHead();
        String orderId = EscrowAbi.orderId(payment.getParticipationId());
        var chain = rpc.order(orderId);
        if (!chain.absent()) {
            throw new Web3Exception(Web3ErrorCode.CONFLICT, "체인에 이 뱃표 번호로 조각보에 등록되지 않은 주문이 있어요.",
                    Map.of("state", chain.state()));
        }
        return new EscrowResponse(orderId, "NONE", null, null, null, null, null, List.of(), payable(participationId), null);
    }

    private List<String> nextActions(long participationId, EscrowOrder order, String state, Long autoConfirmAt) {
        return switch (state) {
            case "NONE", "CREATED" -> {
                var actions = payable(participationId);
                // 발송 기한이 지난 주문은 결제 요청이 거절되므로 PAY 를 안내하지 않는다.
                yield actions.isEmpty() || order.getShipDeadline() > gate.effectiveNow() ? actions : List.of();
            }
            case "FUNDED" -> gate.effectiveNow() > order.getShipDeadline() ? List.of("CLAIM_REFUND") : List.of();
            // 계약 openDispute 와 같은 조건: 자동 구매확정 시각까지만 신고할 수 있다.
            case "SHIPPED" -> autoConfirmAt == null || gate.effectiveNow() <= autoConfirmAt
                    ? List.of("CONFIRM_RECEIPT", "DISPUTE") : List.of("CONFIRM_RECEIPT");
            default -> List.of();
        };
    }

    private List<String> payable(long participationId) {
        return payments.countPayableUsdc(participationId, LocalDateTime.now()) > 0 ? List.of("PAY") : List.of();
    }

    private static EscrowResponse.Pending pending(EscrowOrder order, String state) {
        String kind = order.getPendingKind();
        if (kind == null || PENDING_DONE.getOrDefault(kind, Set.of()).contains(state)
                || order.getPendingAt().isBefore(LocalDateTime.now().minus(PENDING_TIMEOUT))) return null;
        return new EscrowResponse.Pending(kind, order.getPendingChallengeId(), null);
    }
}
