package com.jogakbo.domain.web3.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.PaymentMethodType;
import com.jogakbo.domain.participation.repository.ParticipationPaymentRepository;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.participation.service.CardCheckoutPolicy;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.domain.web3.chain.EscrowAbi;
import com.jogakbo.domain.web3.chain.EscrowCalls;
import com.jogakbo.domain.web3.chain.EscrowRpc;
import com.jogakbo.domain.web3.chain.OperatorWallet;
import com.jogakbo.domain.web3.chain.Web3Settings;
import com.jogakbo.domain.web3.circle.CircleClient;
import com.jogakbo.domain.web3.dto.OrderResponses;
import com.jogakbo.domain.web3.entity.EscrowOrder;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.exception.Web3Exception;
import com.jogakbo.domain.web3.repository.EscrowOrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 안전결제 결제 요청: 서버 DB 값으로 에스크로 주문을 등록(createOrder)하고 구매자 승인용 챌린지 2개를 만든다.
 * 결제 완료는 이 응답이 아니라 확인된 Deposited 이벤트로만 처리한다. RPC · Circle 호출은 DB 트랜잭션 밖에서 한다.
 */
@Service
public class EscrowPaymentService {
    private static final List<ParticipationPayment.Status> PAYABLE = List.of(ParticipationPayment.Status.WAITING,
            ParticipationPayment.Status.ACTION_REQUIRED, ParticipationPayment.Status.FAILED);
    /** 확정되지 않은 createOrder 를 이 시간 안에는 다시 보내지 않는다. */
    private static final Duration CREATE_IN_FLIGHT = Duration.ofMinutes(2);
    /** Web3 서버에 내준 조건은 이 시간이 지나고 체인에 주문이 없을 때만 새 발송 기한으로 다시 낸다. */
    private static final Duration TERMS_HELD = Duration.ofMinutes(10);

    private final MemberAccess members;
    private final ParticipationRepository tickets;
    private final ParticipationPaymentRepository payments;
    private final ProjectRepository projects;
    private final EscrowOrderRepository orders;
    private final EscrowOrderRegistry registry;
    private final EscrowOrderGate gate;
    private final BuyerWalletService wallets;
    private final CircleClient circle;
    private final EscrowRpc rpc;
    private final OperatorWallet operator;
    private final Web3Settings settings;
    private final Web3Idempotency idempotency;
    private final TransactionTemplate transaction;

    public EscrowPaymentService(MemberAccess members, ParticipationRepository tickets,
                                ParticipationPaymentRepository payments, ProjectRepository projects,
                                EscrowOrderRepository orders, EscrowOrderRegistry registry, EscrowOrderGate gate,
                                BuyerWalletService wallets, CircleClient circle, EscrowRpc rpc, OperatorWallet operator,
                                Web3Settings settings, Web3Idempotency idempotency, PlatformTransactionManager manager) {
        this.members = members;
        this.tickets = tickets;
        this.payments = payments;
        this.projects = projects;
        this.orders = orders;
        this.registry = registry;
        this.gate = gate;
        this.wallets = wallets;
        this.circle = circle;
        this.rpc = rpc;
        this.operator = operator;
        this.settings = settings;
        this.idempotency = idempotency;
        this.transaction = new TransactionTemplate(manager);
        this.transaction.setIsolationLevel(Isolation.READ_COMMITTED.value());
    }

    public OrderResponses.PaymentRequest request(Long memberId, long participationId, String userToken, String key) {
        members.findUser(memberId);
        return idempotency.execute(memberId, key, OrderResponses.PaymentRequest.class,
                List.of("payment-request", participationId), () -> prepare(memberId, participationId, userToken));
    }

    /**
     * 별도 Web3 서버(방법 1)가 createOrder 를 보내기 전에 받는 주문 조건. 이 서버는 거래를 보내지 않는다.
     * 같은 뱃표는 같은 조건을 돌려주고, 체인에 다른 조건의 주문이 이미 있으면 내주지 않는다.
     */
    public OrderResponses.Terms issueTerms(long memberId, long participationId) {
        members.findUser(memberId);
        // 이벤트를 읽지 않는 서버가 조건을 내주면 예치해도 결제 완료가 되지 않는다.
        if (!settings.enabled()) throw new Web3Exception(Web3ErrorCode.UNAVAILABLE);
        long projectId = transaction.execute(status -> payable(memberId, participationId).project().getId());
        String buyer = registry.walletOf(memberId).orElseThrow(() -> new Web3Exception(Web3ErrorCode.CONFLICT,
                "지갑을 먼저 등록해 주세요.", Map.of("reason", "BUYER_WALLET_REQUIRED")));
        long head = rpc.confirmedHead();
        var chain = rpc.order(EscrowAbi.orderId(participationId));
        long now = gate.effectiveNow();
        return transaction.execute(status -> {
            projects.findLockedByIdAndStatusIn(projectId, Arrays.asList(ProjectStatus.values()))
                    .orElseThrow(() -> new Web3Exception(Web3ErrorCode.NOT_FOUND));
            var current = payable(memberId, participationId);
            // 이미 체인에 있는 주문은 생성 이벤트부터 읽어야 하므로 배포 블록에서 시작한다.
            var order = registry.prepare(current.ticket(), current.payment(), buyer,
                    chain.absent() ? head : settings.startBlock());
            gate.requireCurrentContract(order);
            if (chain.absent()) {
                if (!"NONE".equals(order.getState()) || order.getCreateTxHash() != null) {
                    throw new Web3Exception(Web3ErrorCode.UNAVAILABLE);
                }
                if (order.getCreateSubmittedAt() != null
                        && order.getCreateSubmittedAt().isBefore(LocalDateTime.now().minus(TERMS_HELD))) {
                    registry.refresh(order, current.project());
                }
                order.issued(LocalDateTime.now());
            } else if (!EscrowOrderRegistry.matches(chain, order)) {
                throw new Web3Exception(Web3ErrorCode.CONFLICT, "체인에 등록된 주문 조건이 조각보 주문과 달라요.",
                        Map.of("reason", "CHAIN_ORDER_MISMATCH", "state", chain.state()));
            } else if (!"CREATED".equals(chain.state())) {
                throw EscrowOrderGate.notAllowed(chain);
            }
            if (order.getShipDeadline() <= now) throw shipDeadlinePassed(order);
            return new OrderResponses.Terms(order.getOrderId(), order.getBuyer(), order.getArtist(), order.getAmountUnits(),
                    EscrowOrderRegistry.at(order.getShipDeadline()), order.getShipDeadline(), order.getEscrowAddress(),
                    order.getUsdcAddress(), chain.absent() ? "NONE" : chain.state());
        });
    }

    private OrderResponses.PaymentRequest prepare(long memberId, long participationId, String userToken) {
        gate.requireOwnTicket(memberId, participationId);
        long projectId = transaction.execute(status -> payable(memberId, participationId).project().getId());
        circle.requireConfigured();
        operator.requireConfigured();
        var wallet = wallets.requireWallet(memberId, userToken);
        long fromBlock = rpc.confirmedHead();
        EscrowOrder order = transaction.execute(status -> {
            projects.findLockedByIdAndStatusIn(projectId, Arrays.asList(ProjectStatus.values()))
                    .orElseThrow(() -> new Web3Exception(Web3ErrorCode.NOT_FOUND));
            var current = payable(memberId, participationId);
            return registry.prepare(current.ticket(), current.payment(), wallet.address(), fromBlock);
        });
        gate.requireCurrentContract(order);
        var before = rpc.order(order.getOrderId());
        if (!before.absent()) requireUnfunded(before, order);
        var balance = wallets.usdcBalance(userToken, wallet.walletId());
        if (balance.compareTo(order.amount()) < 0) {
            throw new Web3Exception(Web3ErrorCode.INSUFFICIENT_BALANCE, Web3ErrorCode.INSUFFICIENT_BALANCE.getMessage(),
                    Map.of("required", order.getAmountUnits(), "balance", balance.toString()));
        }
        // 등록하는 사이 예상 발송일이 바뀌었을 수 있어 응답은 체인에 올린 주문을 다시 읽어 만든다.
        var registered = register(order.getId());
        // 등록을 기다리는 동안 결제 기한이나 상태가 바뀌었으면 챌린지를 만들지 않는다.
        transaction.executeWithoutResult(status -> payable(memberId, participationId));
        String approve = circle.contractChallenge(userToken, wallet.walletId(), settings.usdc(), "approve(address,uint256)",
                List.of(settings.escrow(), registered.getAmountUnits()));
        String deposit = circle.contractChallenge(userToken, wallet.walletId(), settings.escrow(), "deposit(bytes32)",
                List.of(registered.getOrderId()));
        gate.update(registered, row -> row.pending("DEPOSIT", deposit, LocalDateTime.now()));
        return new OrderResponses.PaymentRequest(registered.getOrderId(), registered.getAmountUnits(),
                EscrowOrderRegistry.at(registered.getShipDeadline()), settings.escrow(), List.of(approve, deposit));
    }

    /** 체인에 주문이 없을 때만 운영 지갑으로 만든다. 이미 CREATED 면 조건이 같은지만 확인한다. */
    private EscrowOrder register(long id) {
        return operator.exclusively(() -> {
            var order = orders.findById(id).orElseThrow(() -> new Web3Exception(Web3ErrorCode.NOT_FOUND));
            var chain = rpc.order(order.getOrderId());
            if (chain.absent()) {
                if (order.getCreateTxHash() != null
                        && order.getCreateSubmittedAt().isAfter(LocalDateTime.now().minus(CREATE_IN_FLIGHT))
                        && rpc.receipt(order.getCreateTxHash()).isEmpty()) {
                    throw new Web3Exception(Web3ErrorCode.DUPLICATE, "주문을 체인에 등록하고 있어요. 잠시 후 다시 시도해 주세요.");
                }
                requireShipDeadlineAhead(order);
                operator.send(EscrowCalls.createOrder(order.getOrderId(), order.getBuyer(), order.getArtist(), order.amount(),
                        order.getShipDeadline()), hash -> gate.update(order, row -> {
                            // 서명하는 사이 예상 발송일이 바뀌었으면 옛 기한을 체인에 고정하지 않는다.
                            if (row.getShipDeadline() != order.getShipDeadline()) {
                                throw new Web3Exception(Web3ErrorCode.CONFLICT, "예상 발송일이 방금 바뀌었어요. 다시 결제해 주세요.");
                            }
                            row.createSubmitted(hash, LocalDateTime.now());
                        }));
                chain = rpc.order(order.getOrderId());
                if (chain.absent()) throw new Web3Exception(Web3ErrorCode.UNAVAILABLE);
            }
            requireUnfunded(chain, order);
            return orders.findById(id).orElseThrow(() -> new Web3Exception(Web3ErrorCode.NOT_FOUND));
        });
    }

    private void requireUnfunded(EscrowCalls.ChainOrder chain, EscrowOrder order) {
        gate.requireSameTerms(chain, order);
        if (!"CREATED".equals(chain.state())) throw EscrowOrderGate.notAllowed(chain);
        // 계약은 예치할 때 기한을 보지 않는다. 지난 기한으로 예치하면 곧바로 환불 대상이 되므로 서버가 막는다.
        requireShipDeadlineAhead(order);
    }

    private void requireShipDeadlineAhead(EscrowOrder order) {
        if (order.getShipDeadline() <= gate.effectiveNow()) throw shipDeadlinePassed(order);
    }

    private static Web3Exception shipDeadlinePassed(EscrowOrder order) {
        return new Web3Exception(Web3ErrorCode.CONFLICT, "발송 기한이 지나 안전결제를 열 수 없어요.",
                Map.of("shipDeadline", EscrowOrderRegistry.at(order.getShipDeadline())));
    }

    private Current payable(long memberId, long participationId) {
        var ticket = tickets.findByIdAndMemberId(participationId, memberId)
                .orElseThrow(() -> new Web3Exception(Web3ErrorCode.NOT_FOUND));
        var payment = payments.findByParticipationId(participationId)
                .orElseThrow(() -> new Web3Exception(Web3ErrorCode.NOT_FOUND, "결제 정보가 아직 없어요."));
        var project = ticket.getProject();
        if (payment.getPaymentMethodType() != PaymentMethodType.USDC) {
            throw new Web3Exception(Web3ErrorCode.CONFLICT, "USDC 결제 뱃표만 안전결제를 할 수 있어요.");
        }
        if (project.getStatus() == ProjectStatus.TAKEN_DOWN) {
            throw new Web3Exception(Web3ErrorCode.CONFLICT, "내려간 프로젝트는 결제할 수 없어요.");
        }
        if (!PAYABLE.contains(payment.getStatus()) || payment.hasBeenPaid() || !CardCheckoutPolicy.payable(ticket, project)
                || project.getFailureDecisionPendingAt() != null) {
            throw new Web3Exception(Web3ErrorCode.CONFLICT, "지금은 결제할 수 없는 뱃표예요.",
                    Map.of("paymentStatus", payment.getStatus().name()));
        }
        if (!LocalDateTime.now().isBefore(CardCheckoutPolicy.deadline(project, payment))) {
            throw new Web3Exception(Web3ErrorCode.CONFLICT, "결제 기한이 지났어요.",
                    Map.of("paymentStatus", payment.getStatus().name()));
        }
        return new Current(ticket, payment, project);
    }

    private record Current(Participation ticket, ParticipationPayment payment, Project project) {}
}
