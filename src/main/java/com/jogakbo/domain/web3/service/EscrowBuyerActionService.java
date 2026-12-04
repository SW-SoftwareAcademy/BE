package com.jogakbo.domain.web3.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.web3.chain.EscrowAbi;
import com.jogakbo.domain.web3.chain.Web3Settings;
import com.jogakbo.domain.web3.circle.CircleClient;
import com.jogakbo.domain.web3.dto.OrderResponses;
import com.jogakbo.domain.web3.entity.EscrowDisputeEvidence;
import com.jogakbo.domain.web3.entity.EscrowOrder;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.exception.Web3Exception;
import com.jogakbo.domain.web3.repository.EscrowDisputeEvidenceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 예치 이후 구매자 행동(환불 청구 · 구매확정 · 분쟁). 조건은 체인 주문 값으로 확인하고 챌린지만 만든다.
 * 서버는 대신 서명하지 않으며 상태는 이벤트가 확인된 뒤에 바뀐다.
 */
@Service
@RequiredArgsConstructor
public class EscrowBuyerActionService {
    private static final int MAX_DESCRIPTION = 1000;

    private enum Action {
        CLAIM_REFUND("claimRefund(bytes32)"), CONFIRM_RECEIPT("confirmReceipt(bytes32)"), DISPUTE("openDispute(bytes32)");

        private final String signature;

        Action(String signature) {
            this.signature = signature;
        }
    }

    private final MemberAccess members;
    private final EscrowOrderGate gate;
    private final BuyerWalletService wallets;
    private final CircleClient circle;
    private final Web3Settings settings;
    private final Web3Idempotency idempotency;
    private final DisputeEvidenceFiles files;
    private final EscrowDisputeEvidenceRepository evidences;

    public OrderResponses.Challenge refund(Long memberId, long participationId, String userToken, String key) {
        return act(memberId, participationId, userToken, key, Action.CLAIM_REFUND);
    }

    public OrderResponses.Challenge confirmReceipt(Long memberId, long participationId, String userToken, String key) {
        return act(memberId, participationId, userToken, key, Action.CONFIRM_RECEIPT);
    }

    public OrderResponses.Dispute dispute(Long memberId, long participationId, String userToken, String key,
                                          String description, List<MultipartFile> uploads) {
        members.findUser(memberId);
        String text = description == null ? "" : description.strip();
        if (text.isEmpty()) throw new Web3Exception(Web3ErrorCode.INVALID, "어떤 문제인지 적어 주세요.");
        if (text.length() > MAX_DESCRIPTION) {
            throw new Web3Exception(Web3ErrorCode.INVALID, "설명은 " + MAX_DESCRIPTION + "자까지 쓸 수 있어요.");
        }
        var photos = files.read(uploads);
        var fingerprint = new ArrayList<Object>(List.of("dispute", participationId, text));
        photos.forEach(photo -> fingerprint.add(photo.digest()));
        return idempotency.execute(memberId, key, OrderResponses.Dispute.class, fingerprint, () -> {
            var prepared = challenge(memberId, participationId, userToken, Action.DISPUTE);
            String evidenceId = UUID.randomUUID().toString();
            var keys = files.store(photos);
            try {
                evidences.save(new EscrowDisputeEvidence(evidenceId, participationId, memberId, prepared.challengeId(), text,
                        String.join(",", keys), LocalDateTime.now()));
            } catch (RuntimeException failure) {
                files.delete(keys);
                throw failure;
            }
            pending(prepared, Action.DISPUTE);
            return new OrderResponses.Dispute(prepared.challengeId(), evidenceId);
        });
    }

    private OrderResponses.Challenge act(Long memberId, long participationId, String userToken, String key, Action action) {
        members.findUser(memberId);
        return idempotency.execute(memberId, key, OrderResponses.Challenge.class, List.of(action.name(), participationId), () -> {
            var prepared = challenge(memberId, participationId, userToken, action);
            pending(prepared, action);
            return new OrderResponses.Challenge(prepared.challengeId());
        });
    }

    private Prepared challenge(long memberId, long participationId, String userToken, Action action) {
        gate.requireOwnTicket(memberId, participationId);
        circle.requireConfigured();
        var wallet = wallets.requireWallet(memberId, userToken);
        var order = gate.registered(participationId);
        var chain = gate.onChain(order);
        if (!chain.buyer().equals(EscrowAbi.address(wallet.address()))) throw new Web3Exception(Web3ErrorCode.FORBIDDEN);
        boolean allowed = switch (action) {
            case CLAIM_REFUND -> "FUNDED".equals(chain.state()) && gate.effectiveNow() > chain.shipDeadline();
            case CONFIRM_RECEIPT -> "SHIPPED".equals(chain.state());
            // 배송 도착 뒤에는 구매확정 기간 안에만 신고할 수 있다.
            case DISPUTE -> chain.disputable(gate.effectiveNow());
        };
        if (!allowed) throw EscrowOrderGate.notAllowed(chain);
        return new Prepared(order, circle.contractChallenge(userToken, wallet.walletId(), settings.escrow(), action.signature,
                List.of(order.getOrderId())));
    }

    private void pending(Prepared prepared, Action action) {
        gate.update(prepared.order(), row -> row.pending(action.name(), prepared.challengeId(), LocalDateTime.now()));
    }

    private record Prepared(EscrowOrder order, String challengeId) {}
}
