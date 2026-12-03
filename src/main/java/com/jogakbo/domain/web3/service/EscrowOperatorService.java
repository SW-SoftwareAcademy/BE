package com.jogakbo.domain.web3.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.web3.chain.EscrowAbi;
import com.jogakbo.domain.web3.chain.EscrowCalls;
import com.jogakbo.domain.web3.chain.EscrowRpc;
import com.jogakbo.domain.web3.chain.OperatorWallet;
import com.jogakbo.domain.web3.chain.Web3Settings;
import com.jogakbo.domain.web3.dto.OrderResponses;
import com.jogakbo.domain.web3.dto.Web3Requests;
import com.jogakbo.domain.web3.entity.EscrowOperatorRecord;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.exception.Web3Exception;
import com.jogakbo.domain.web3.repository.EscrowOperatorRecordRepository;
import com.jogakbo.domain.web3.repository.EscrowOrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * 관리자 운영 기록: 집화 확인(confirmShipment) · 배송 도착(confirmDelivery) · 분쟁 판정(resolveDispute)을 운영 지갑으로 보내고,
 * 구매확정 기간이 지난 주문의 자동 정산(releaseAfterConfirmWindow)을 실행한다.
 * 송장 등록만으로 자동 호출하지 않는다. 뱃표 · 정산 상태는 이벤트 확인 뒤에 바뀐다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EscrowOperatorService {
    /** 확정되지 않은 운영 거래가 있으면 이 시간 안에는 같은 기록을 다시 보내지 않는다. */
    private static final Duration IN_FLIGHT = Duration.ofMinutes(2);
    private static final int AUTO_CONFIRM_BATCH = 20;

    private final MemberAccess members;
    private final EscrowOrderGate gate;
    private final EscrowRpc rpc;
    private final OperatorWallet operator;
    private final Web3Idempotency idempotency;
    private final EscrowOperatorRecordRepository records;
    private final EscrowOrderRepository orders;
    private final Web3Settings settings;

    public OrderResponses.Operation shipment(Long adminId, long participationId, String key, Web3Requests.Shipment request) {
        members.findAdmin(adminId);
        String carrier = text(request.carrier(), 100, "택배사를 확인해 주세요.");
        String trackingNumber = text(request.trackingNumber(), 100, "송장 번호를 확인해 주세요.");
        OffsetDateTime pickedUpAt = past(request.pickedUpAt(), "집화 시각을 확인해 주세요. (예: 2026-12-10T10:00:00+09:00)");
        return idempotency.execute(adminId, key, OrderResponses.Operation.class,
                List.of("shipment", participationId, carrier, trackingNumber, pickedUpAt.toInstant().toString()),
                () -> operator.exclusively(() -> {
                    var order = gate.registered(participationId);
                    var chain = gate.onChain(order);
                    if (!"FUNDED".equals(chain.state()) || gate.effectiveNow() > chain.shipDeadline()) {
                        throw EscrowOrderGate.notAllowed(chain);
                    }
                    requireNoPendingTransaction(participationId, EscrowOperatorRecord.Kind.SHIPMENT);
                    String hash = operator.send(EscrowCalls.confirmShipment(order.getOrderId()), submitted -> records.save(
                            EscrowOperatorRecord.shipment(participationId, adminId, carrier, trackingNumber, local(pickedUpAt), submitted)));
                    return new OrderResponses.Operation(order.getOrderId(), "SHIPPED", hash);
                }));
    }

    /** 택배 조회의 배달 완료를 기록한다. 구매확정 기간은 계약에 남은 이 거래의 블록 시각부터 센다. */
    public OrderResponses.Delivery delivery(Long adminId, long participationId, String key, Web3Requests.Delivery request) {
        members.findAdmin(adminId);
        String carrier = text(request.carrier(), 100, "택배사를 확인해 주세요.");
        String trackingNumber = text(request.trackingNumber(), 100, "송장 번호를 확인해 주세요.");
        OffsetDateTime deliveredAt = past(request.deliveredAt(), "배달 완료 시각을 확인해 주세요. (예: 2026-12-15T10:00:00+09:00)");
        return idempotency.execute(adminId, key, OrderResponses.Delivery.class,
                List.of("delivery", participationId, carrier, trackingNumber, deliveredAt.toInstant().toString()),
                () -> operator.exclusively(() -> {
                    var order = gate.registered(participationId);
                    var chain = gate.onChain(order);
                    if (!"SHIPPED".equals(chain.state()) || chain.deliveredAt() != 0) {
                        throw refused(chain, "deliveredAt", chain.deliveredAt());
                    }
                    requireNoPendingTransaction(participationId, EscrowOperatorRecord.Kind.DELIVERY);
                    String hash = operator.send(EscrowCalls.confirmDelivery(order.getOrderId()), submitted -> records.save(
                            EscrowOperatorRecord.delivery(participationId, adminId, carrier, trackingNumber, local(deliveredAt), submitted)));
                    var recorded = rpc.order(order.getOrderId());
                    if (recorded.deliveredAt() == 0) throw new Web3Exception(Web3ErrorCode.UNAVAILABLE);
                    return new OrderResponses.Delivery(order.getOrderId(), "SHIPPED",
                            EscrowOrderRegistry.at(recorded.deliveredAt()), EscrowOrderRegistry.at(recorded.autoConfirmAt()), hash);
                }));
    }

    /** 구매확정 기간이 지난 주문의 작가 정산을 운영 지갑으로 바로 실행한다. */
    public OrderResponses.Operation autoConfirm(Long adminId, long participationId, String key) {
        members.findAdmin(adminId);
        return idempotency.execute(adminId, key, OrderResponses.Operation.class, List.of("auto-confirmation", participationId),
                () -> operator.exclusively(() -> {
                    var order = gate.registered(participationId);
                    var chain = gate.onChain(order);
                    // 계약은 block.timestamp 로 확인하므로 서버 시계가 아니라 최신 블록 시각으로 본다.
                    if (!chain.autoConfirmDue(rpc.latestTime().getEpochSecond())) {
                        throw refused(chain, "autoConfirmAt", chain.autoConfirmAt());
                    }
                    requireNoPendingTransaction(participationId, EscrowOperatorRecord.Kind.AUTO_CONFIRM);
                    String hash = operator.send(EscrowCalls.releaseAfterConfirmWindow(order.getOrderId()), submitted ->
                            records.save(EscrowOperatorRecord.autoConfirm(participationId, adminId, submitted)));
                    return new OrderResponses.Operation(order.getOrderId(), "RELEASED", hash);
                }));
    }

    /** 구매확정 기간이 지난 주문을 한 묶음 정산한다. 이어서 볼 내부 주문 ID 를 돌려주고, 끝까지 봤으면 0. */
    public long releaseDue(long after) {
        var before = LocalDateTime.ofInstant(rpc.latestTime().minusSeconds(EscrowAbi.CONFIRM_WINDOW_SECONDS), ZoneId.systemDefault());
        var due = orders.findAutoConfirmable(settings.escrow(), before, after, PageRequest.of(0, AUTO_CONFIRM_BATCH));
        for (var order : due) {
            try {
                releaseIfDue(order.getParticipationId());
            } catch (RuntimeException failure) {
                log.warn("자동 구매확정 보류: 내부 주문 ID {}", order.getId());
            }
        }
        return due.size() < AUTO_CONFIRM_BATCH ? 0 : due.getLast().getId();
    }

    private void releaseIfDue(long participationId) {
        operator.exclusivelyForAutoConfirm(() -> {
            var order = gate.registered(participationId);
            var chain = gate.onChain(order);
            // 구매확정 · 다른 서버의 실행이 먼저 끝났거나 보낸 거래를 기다리는 중이면 보내지 않는다.
            if (!chain.autoConfirmDue(rpc.latestTime().getEpochSecond())
                    || pendingTransaction(participationId, EscrowOperatorRecord.Kind.AUTO_CONFIRM)) {
                return null;
            }
            return operator.sendAutoConfirm(order.getOrderId(), submitted -> records.save(
                    EscrowOperatorRecord.autoConfirm(participationId, EscrowOperatorRecord.SYSTEM, submitted)));
        });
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
        if (pendingTransaction(participationId, kind)) {
            throw new Web3Exception(Web3ErrorCode.DUPLICATE, "앞서 보낸 거래를 확인하고 있어요. 잠시 후 다시 확인해 주세요.");
        }
    }

    private boolean pendingTransaction(long participationId, EscrowOperatorRecord.Kind kind) {
        var latest = records.findByParticipationIdOrderById(participationId).stream()
                .filter(record -> record.getKind().equals(kind.name())).reduce((earlier, later) -> later);
        return latest.isPresent() && latest.get().getCreatedAt().isAfter(LocalDateTime.now().minus(IN_FLIGHT))
                && rpc.receipt(latest.get().getTxHash()).isEmpty();
    }

    /** 배송 도착 · 자동 구매확정이 거절될 때의 data: 체인 상태와 관련 시각(없으면 null). */
    private static Web3Exception refused(EscrowCalls.ChainOrder chain, String field, long epochSecond) {
        var data = new LinkedHashMap<String, Object>();
        data.put("state", chain.state());
        data.put(field, epochSecond == 0 ? null : EscrowOrderGate.iso(epochSecond));
        return new Web3Exception(Web3ErrorCode.CONFLICT, Web3ErrorCode.CONFLICT.getMessage(), data);
    }

    private static String text(String value, int maximum, String message) {
        String text = value == null ? "" : value.strip();
        if (text.isEmpty() || text.length() > maximum) throw new Web3Exception(Web3ErrorCode.INVALID, message);
        return text;
    }

    private static OffsetDateTime past(String value, String message) {
        try {
            var parsed = OffsetDateTime.parse(value == null ? "" : value.strip());
            if (!parsed.toInstant().isAfter(Instant.now())) return parsed;
        } catch (DateTimeParseException invalid) {
            // 아래의 같은 입력 오류로 처리한다.
        }
        throw new Web3Exception(Web3ErrorCode.INVALID, message);
    }

    private static LocalDateTime local(OffsetDateTime time) {
        return time.atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
    }
}
