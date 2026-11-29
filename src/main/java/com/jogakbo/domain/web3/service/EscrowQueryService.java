package com.jogakbo.domain.web3.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.web3.chain.EscrowAbi;
import com.jogakbo.domain.web3.dto.EscrowResponse;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.repository.EscrowOrderRepository;
import com.jogakbo.domain.web3.repository.EscrowEventRepository;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

@Service @RequiredArgsConstructor
public class EscrowQueryService {
    private final MemberAccess members;
    private final ParticipationRepository tickets;
    private final EscrowOrderRepository orders;
    private final EscrowEventRepository events;
    private final EscrowSyncService sync;
    private final com.jogakbo.domain.participation.repository.ParticipationPaymentRepository payments;
    private final com.jogakbo.domain.web3.chain.EscrowRpc rpc;

    public EscrowResponse get(Long memberId,long participationId) {
        members.findFan(memberId);
        var owner=tickets.findMemberIdById(participationId).orElseThrow(()->new CustomException(Web3ErrorCode.NOT_FOUND));
        if(!owner.equals(memberId))throw new CustomException(Web3ErrorCode.FORBIDDEN);
        var initial=orders.findByParticipationId(participationId).orElseThrow(()->new CustomException(Web3ErrorCode.NOT_FOUND));
        // 과거 이력을 한 번에 전부 읽지 못한 경우 캐시를 현재 체인 상태로 표시하지 않는다.
        if(!sync.sync(initial.getId()))throw new CustomException(Web3ErrorCode.UNAVAILABLE);
        var order=orders.findByParticipationId(participationId).orElseThrow();
        var transactions=events.findByOrderIdOrderByBlockNumberAscLogIndexAsc(order.getOrderId()).stream().map(event->
                new EscrowResponse.Transaction(switch(EscrowAbi.Kind.valueOf(event.getKind())) {
                    case CREATED -> "CREATE";case DEPOSITED -> "DEPOSIT";case SHIPPED -> "SHIP";
                    case RELEASED -> "RELEASE";case REFUNDED -> "REFUND";case DISPUTED -> "DISPUTE";
                },event.getTxHash(),event.getBlockNumber(),event.getConfirmedAt().atZone(ZoneId.systemDefault()).toOffsetDateTime())).toList();
        long effectiveNow=Math.max(Instant.now().getEpochSecond(),rpc.latestTime().getEpochSecond());
        List<String> actions=switch(order.getState()) {
            case "NONE","CREATED" -> payments.countPayableUsdc(participationId,java.time.LocalDateTime.now())>0?List.of("PAY"):List.of();
            case "FUNDED" -> effectiveNow>order.getShipDeadline()?List.of("CLAIM_REFUND"):List.of();
            case "SHIPPED" -> List.of("CONFIRM_RECEIPT","DISPUTE");
            default -> List.of();
        };
        boolean none="NONE".equals(order.getState());
        return new EscrowResponse(order.getOrderId(),order.getState(),none?null:order.getAmountUnits(),
                none?null:Instant.ofEpochSecond(order.getShipDeadline()).atZone(ZoneId.of("Asia/Seoul")).toOffsetDateTime(),
                null,transactions,actions);
    }
}
