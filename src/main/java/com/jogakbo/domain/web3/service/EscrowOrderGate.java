package com.jogakbo.domain.web3.service;

import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.domain.web3.chain.EscrowCalls;
import com.jogakbo.domain.web3.chain.EscrowRpc;
import com.jogakbo.domain.web3.chain.Web3Settings;
import com.jogakbo.domain.web3.entity.EscrowOrder;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.exception.Web3Exception;
import com.jogakbo.domain.web3.repository.EscrowOrderRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/** 구매자 · 운영 요청이 함께 쓰는 확인: 본인 뱃표, 등록된 주문, 체인 주문 일치, 주문 행 갱신. */
@Component
public class EscrowOrderGate {
    private final ParticipationRepository tickets;
    private final ProjectRepository projects;
    private final EscrowOrderRepository orders;
    private final EscrowRpc rpc;
    private final Web3Settings settings;
    private final TransactionTemplate transaction;

    public EscrowOrderGate(ParticipationRepository tickets, ProjectRepository projects, EscrowOrderRepository orders,
                           EscrowRpc rpc, Web3Settings settings, PlatformTransactionManager manager) {
        this.tickets = tickets;
        this.projects = projects;
        this.orders = orders;
        this.rpc = rpc;
        this.settings = settings;
        this.transaction = new TransactionTemplate(manager);
        this.transaction.setIsolationLevel(Isolation.READ_COMMITTED.value());
    }

    public void requireOwnTicket(long memberId, long participationId) {
        var owner = tickets.findMemberIdById(participationId)
                .orElseThrow(() -> new Web3Exception(Web3ErrorCode.NOT_FOUND));
        if (owner != memberId) throw new Web3Exception(Web3ErrorCode.FORBIDDEN);
    }

    public EscrowOrder registered(long participationId) {
        var order = orders.findByParticipationId(participationId)
                .orElseThrow(() -> new Web3Exception(Web3ErrorCode.NOT_FOUND));
        requireCurrentContract(order);
        return order;
    }

    public void requireCurrentContract(EscrowOrder order) {
        if (!order.getEscrowAddress().equals(settings.escrow()) || !order.getUsdcAddress().equals(settings.usdc())) {
            throw new Web3Exception(Web3ErrorCode.UNAVAILABLE);
        }
    }

    /** 네트워크와 계약을 확인한 뒤의 체인 주문. 등록 조건과 다르면 어떤 거래도 만들지 않는다. */
    public EscrowCalls.ChainOrder onChain(EscrowOrder order) {
        rpc.confirmedHead();
        var chain = rpc.order(order.getOrderId());
        if (chain.absent()) throw new Web3Exception(Web3ErrorCode.NOT_FOUND, "체인에 등록된 주문이 없어요.");
        requireSameTerms(chain, order);
        return chain;
    }

    public void requireSameTerms(EscrowCalls.ChainOrder chain, EscrowOrder order) {
        if (!EscrowOrderRegistry.matches(chain, order)) {
            throw new Web3Exception(Web3ErrorCode.CONFLICT, "체인에 등록된 주문 조건이 조각보 주문과 달라요.",
                    Map.of("state", chain.state()));
        }
    }

    /** 서버 시간과 최신 블록 시간 중 늦은 쪽. 다음 거래는 그 이후 블록에 담기므로 계약의 block.timestamp 와 맞는다. */
    public long effectiveNow() {
        return Math.max(Instant.now().getEpochSecond(), rpc.latestTime().getEpochSecond());
    }

    public static Web3Exception notAllowed(EscrowCalls.ChainOrder chain) {
        var data = new LinkedHashMap<String, Object>();
        data.put("state", chain.state());
        data.put("shipDeadline", iso(chain.shipDeadline()));
        data.put("autoConfirmAt", chain.deliveredAt() == 0 ? null : iso(chain.autoConfirmAt()));
        return new Web3Exception(Web3ErrorCode.CONFLICT, Web3ErrorCode.CONFLICT.getMessage(), data);
    }

    public static String iso(long epochSecond) {
        return DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(EscrowOrderRegistry.at(epochSecond));
    }

    /** 이벤트 반영과 같은 프로젝트 잠금 아래에서 주문 행을 바꿔 version 충돌을 피한다. */
    public void update(EscrowOrder order, Consumer<EscrowOrder> change) {
        transaction.executeWithoutResult(status -> {
            projects.findLockedByIdAndStatusIn(order.getProjectId(), Arrays.asList(ProjectStatus.values()))
                    .orElseThrow(() -> new Web3Exception(Web3ErrorCode.NOT_FOUND));
            change.accept(orders.findById(order.getId()).orElseThrow(() -> new Web3Exception(Web3ErrorCode.NOT_FOUND)));
        });
    }
}
