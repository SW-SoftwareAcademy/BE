package com.jogakbo.domain.web3.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.web3.chain.EscrowCalls;
import com.jogakbo.domain.web3.chain.EscrowRpc;
import com.jogakbo.domain.web3.chain.OperatorWallet;
import com.jogakbo.domain.web3.dto.OrderResponses;
import com.jogakbo.domain.web3.dto.Web3Requests;
import com.jogakbo.domain.web3.entity.EscrowOperatorRecord;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.exception.Web3Exception;
import com.jogakbo.domain.web3.repository.EscrowOperatorRecordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * 관리자 운영 기록: 집화 확인(confirmShipment)과 분쟁 판정(resolveDispute)을 운영 지갑으로 보낸다.
 * 송장 등록만으로 자동 호출하지 않는다. 뱃표 · 정산 상태는 이벤트 확인 뒤에 바뀐다.
 */
@Service
@RequiredArgsConstructor
public class EscrowOperatorService {
    /** 확정되지 않은 운영 거래가 있으면 이 시간 안에는 같은 기록을 다시 보내지 않는다. */
    private static final Duration IN_FLIGHT = Duration.ofMinutes(2);

    private final MemberAccess members;
    private final EscrowOrderGate gate;
    private final EscrowRpc rpc;
    private final OperatorWallet operator;
    private final Web3Idempotency idempotency;
    private final EscrowOperatorRecordRepository records;

    public OrderResponses.Operation shipment(Long adminId, long participationId, String key, Web3Requests.Shipment request) {
        members.findAdmin(adminId);
        String carrier = text(request.carrier(), 100, "택배사를 확인해 주세요.");
        String trackingNumber = text(request.trackingNumber(), 100, "송장 번호를 확인해 주세요.");
        OffsetDateTime pickedUpAt = pickedUpAt(request.pickedUpAt());
        return idempotency.execute(adminId, key, OrderResponses.Operation.class,
                List.of("shipment", participationId, carrier, trackingNumber, pickedUpAt.toInstant().toString()),
                () -> operator.exclusively(() -> {
                    var order = gate.registered(participationId);
                    var chain = gate.onChain(order);
                    if (!"FUNDED".equals(chain.state()) || gate.effectiveNow() > chain.shipDeadline()) {
                        throw EscrowOrderGate.notAllowed(chain);
                    }
                    requireNoPendingTransaction(participationId, EscrowOperatorRecord.Kind.SHIPMENT);
                    var local = pickedUpAt.atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
                    String hash = operator.send(EscrowCalls.confirmShipment(order.getOrderId()), submitted -> records.save(
                            EscrowOperatorRecord.shipment(participationId, adminId, carrier, trackingNumber, local, submitted)));
                    return new OrderResponses.Operation(order.getOrderId(), "SHIPPED", hash);
                }));
    }

    public OrderResponses.Operation resolve(Long adminId, long participationId, String key, Web3Requests.Resolution request) {
        members.findAdmin(adminId);
        if (request.refundToBuyer() == null) throw new Web3Exception(Web3ErrorCode.INVALID, "환불 여부를 골라 주세요.");
        boolean refund = request.refundToBuyer();
        String reason = text(request.reason(), 500, "판정 사유를 500자 이하로 적어 주세요.");
        return idempotency.execute(adminId, key, OrderResponses.Operation.class,
                List.of("resolution", participationId, refund, reason), () -> operator.exclusively(() -> {
                    var order = gate.registered(participationId);
                    var chain = gate.onChain(order);
                    if (!"DISPUTED".equals(chain.state())) throw EscrowOrderGate.notAllowed(chain);
                    requireNoPendingTransaction(participationId, EscrowOperatorRecord.Kind.RESOLUTION);
                    String hash = operator.send(EscrowCalls.resolveDispute(order.getOrderId(), refund, reason), submitted ->
                            records.save(EscrowOperatorRecord.resolution(participationId, adminId, refund, reason, submitted)));
                    return new OrderResponses.Operation(order.getOrderId(), refund ? "REFUNDED" : "RELEASED", hash);
                }));
    }

    private void requireNoPendingTransaction(long participationId, EscrowOperatorRecord.Kind kind) {
        var latest = records.findByParticipationIdOrderById(participationId).stream()
                .filter(record -> record.getKind().equals(kind.name())).reduce((earlier, later) -> later);
        if (latest.isPresent() && latest.get().getCreatedAt().isAfter(LocalDateTime.now().minus(IN_FLIGHT))
                && rpc.receipt(latest.get().getTxHash()).isEmpty()) {
            throw new Web3Exception(Web3ErrorCode.DUPLICATE, "앞서 보낸 거래를 확인하고 있어요. 잠시 후 다시 확인해 주세요.");
        }
    }

    private static String text(String value, int maximum, String message) {
        String text = value == null ? "" : value.strip();
        if (text.isEmpty() || text.length() > maximum) throw new Web3Exception(Web3ErrorCode.INVALID, message);
        return text;
    }

    private static OffsetDateTime pickedUpAt(String value) {
        try {
            var parsed = OffsetDateTime.parse(value == null ? "" : value.strip());
            if (!parsed.toInstant().isAfter(Instant.now())) return parsed;
        } catch (DateTimeParseException invalid) {
            // 아래의 같은 입력 오류로 처리한다.
        }
        throw new Web3Exception(Web3ErrorCode.INVALID, "집화 시각을 확인해 주세요. (예: 2026-12-10T10:00:00+09:00)");
    }
}
