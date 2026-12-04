package com.jogakbo.domain.web3.service;

import com.jogakbo.domain.participation.entity.*;
import com.jogakbo.domain.participation.repository.ParticipationPaymentRepository;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.participation.service.CardCheckoutPolicy;
import com.jogakbo.domain.participation.service.FundingLifecycleService;
import com.jogakbo.domain.participation.service.PaymentRefundService;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.domain.web3.chain.EscrowAbi;
import com.jogakbo.domain.web3.entity.EscrowEventLog;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.repository.EscrowEventRepository;
import com.jogakbo.domain.web3.repository.EscrowOrderRepository;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

@Service @RequiredArgsConstructor
public class EscrowEventApplier {
    private final ProjectRepository projects;
    private final EscrowOrderRepository orders;
    private final EscrowEventRepository events;
    private final ParticipationRepository tickets;
    private final ParticipationPaymentRepository payments;
    private final FundingLifecycleService lifecycle;
    private final PaymentRefundService refunds;
    private final EscrowSettlementSync settlements;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void apply(long id,long projectId,long expectedNextBlock,long toBlock,String blockHash,List<Verified> batch) {
        var project=projects.findLockedByIdAndStatusIn(projectId,Arrays.asList(ProjectStatus.values())).orElseThrow(EscrowEventApplier::conflict);
        var order=orders.findById(id).orElseThrow(EscrowEventApplier::conflict);
        if(order.getProjectId()!=projectId || order.getNextBlock()!=expectedNextBlock) return;
        var ticket=tickets.findByIdAndMemberId(order.getParticipationId(),
                // The owner ID is loaded from the participation itself, never supplied by the app.
                paymentsOwner(order.getParticipationId())).orElseThrow(EscrowEventApplier::conflict);
        var payment=payments.findByParticipationId(ticket.getId()).orElseThrow(EscrowEventApplier::conflict);
        if(ticket.getProject().getId()!=projectId || payment.getPaymentMethodType()!=PaymentMethodType.USDC || payment.getTotalAmountUsdc()==null
                || !payment.getTotalAmountUsdc().movePointRight(6).toBigIntegerExact().equals(order.amount())) throw conflict();
        LocalDateTime now=LocalDateTime.now();
        for(var verified:batch) {
            var event=verified.event();var at=verified.time();
            if(!event.orderId().equals(order.getOrderId()) || !event.contract().equals(order.getEscrowAddress())
                    || event.blockNumber()<expectedNextBlock || event.blockNumber()>toBlock) throw conflict();
            var previous=events.findByTxHashAndLogIndex(event.txHash(),event.logIndex());
            if(previous.isPresent()) {
                var saved=previous.get();
                if(!saved.getOrderId().equals(event.orderId()) || !saved.getKind().equals(event.kind().name())
                        || saved.getBlockNumber()!=event.blockNumber() || !saved.getBlockHash().equals(event.blockHash())
                        || !java.util.Objects.equals(saved.getAmountUnits(),event.amount()==null?null:event.amount().toString())) throw conflict();
                continue;
            }
            if(event.amount()!=null && !event.amount().equals(order.amount())) throw conflict();
            switch(event.kind()) {
                case CREATED -> {
                    if(!order.getState().equals("NONE") || !order.getBuyer().equals(event.actor())
                            || !order.getArtist().equals(event.artist()) || event.shipDeadline().longValueExact()!=order.getShipDeadline()
                            || !at.atZone(java.time.ZoneId.systemDefault()).toInstant().isBefore(java.time.Instant.ofEpochSecond(order.getShipDeadline()))) throw conflict();
                    order.advance("CREATED");
                }
                case DEPOSITED -> {
                    if(!order.getState().equals("CREATED") || !order.getBuyer().equals(event.actor()) || payment.hasBeenPaid()) throw conflict();
                    boolean eligible=CardCheckoutPolicy.payable(ticket,project)
                            && List.of(ParticipationPayment.Status.WAITING,ParticipationPayment.Status.ACTION_REQUIRED,ParticipationPayment.Status.FAILED).contains(payment.getStatus())
                            && at.isBefore(CardCheckoutPolicy.deadline(project,payment))
                            && !at.isBefore(payment.getCreatedAt().minusSeconds(1));
                    if(eligible) {
                        payment.recordEscrowDeposit(event.txHash(),at,now);
                        lifecycle.advanceLocked(project,now);
                    } else payment.recordEscrowDepositForReview(event.txHash(),at,now);
                    order.advance("FUNDED");
                }
                case SHIPPED -> {
                    if(!order.getState().equals("FUNDED") || at.atZone(java.time.ZoneId.systemDefault()).toEpochSecond()>order.getShipDeadline()) throw conflict();
                    order.advance("SHIPPED");
                }
                case DELIVERED -> {
                    // 계약은 도착 기록 거래의 블록 시각 + 구매확정 기간을 알린다. 이 서버는 저장한 확인 시각에서 같은 값을 계산한다.
                    if(!order.getState().equals("SHIPPED") || event.autoConfirmAt().longValueExact()
                            !=at.atZone(java.time.ZoneId.systemDefault()).toEpochSecond()+EscrowAbi.CONFIRM_WINDOW_SECONDS) throw conflict();
                }
                case AUTO_CONFIRMED -> {
                    // 같은 거래의 Released 가 정산을 반영한다.
                    if(!order.getState().equals("SHIPPED")) throw conflict();
                }
                case DISPUTED -> {
                    if(!order.getState().equals("SHIPPED") || !order.getBuyer().equals(event.actor())) throw conflict();
                    order.advance("DISPUTED");
                }
                case RELEASED -> {
                    if(!List.of("SHIPPED","DISPUTED").contains(order.getState()) || !order.getArtist().equals(event.actor())
                            || payment.getStatus()!=ParticipationPayment.Status.PAID) throw conflict();
                    order.released(at,event.txHash());
                }
                case REFUNDED -> {
                    if(!List.of("FUNDED","DISPUTED").contains(order.getState()) || !order.getBuyer().equals(event.actor())
                            || payment.getPaidAt()==null || payment.getStatus()==ParticipationPayment.Status.REFUNDED) throw conflict();
                    if(order.getState().equals("FUNDED") && at.atZone(java.time.ZoneId.systemDefault()).toEpochSecond()<=order.getShipDeadline()) throw conflict();
                    refunds.completeEscrow(payment,ticket,at,now);
                    if(payment.getStatus()!=ParticipationPayment.Status.REFUNDED) throw conflict();
                    order.refunded(at);
                }
            }
            events.save(new EscrowEventLog(event,at));
        }
        order.checkpoint(toBlock,blockHash);
        settlements.refresh(projectId);
    }

    private Long paymentsOwner(Long participationId) {
        return tickets.findMemberIdById(participationId).orElseThrow(EscrowEventApplier::conflict);
    }
    private static CustomException conflict(){return new CustomException(Web3ErrorCode.UNAVAILABLE);}
    public record Verified(EscrowAbi.Event event,LocalDateTime time){}
}
