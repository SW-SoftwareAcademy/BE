package com.jogakbo.domain.web3.service;

import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.PaymentMethodType;
import com.jogakbo.domain.participation.repository.ParticipationWalletRepository;
import com.jogakbo.domain.web3.chain.Web3Settings;
import com.jogakbo.domain.web3.entity.EscrowOrder;
import com.jogakbo.domain.web3.repository.EscrowOrderRepository;
import com.jogakbo.global.common.ExchangeRates;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.time.ZoneId;

@Service @RequiredArgsConstructor
public class EscrowOrderRegistry {
    private final Web3Settings settings;
    private final ExchangeRates rates;
    private final ParticipationWalletRepository wallets;
    private final EscrowOrderRepository orders;

    /** 금액 조건은 결제 생성 트랜잭션에서 고정한다. 이벤트 관측 시 현재 환율로 추측하지 않는다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void open(Participation ticket, ParticipationPayment payment) {
        if (!settings.enabled() || payment.getPaymentMethodType() != PaymentMethodType.USDC) return;
        // Web3 adapter의 USD→USDC(6자리) 계약. 기존 서버 USD 환산의 반올림을 그대로 사용한다.
        rates.usd(payment.getTotalAmount()).filter(amount -> amount.signum() > 0).ifPresent(payment::snapshotUsdc);
        if (payment.getTotalAmountUsdc() == null || orders.findByParticipationId(ticket.getId()).isPresent()) return;
        var buyer = wallets.findByMemberId(ticket.getMemberId());
        var artist = wallets.findByMemberId(ticket.getProject().getArtist().getMember().getId());
        var shippingDate = ticket.getProject().getExpectedShippingDate();
        if (buyer.isEmpty() || artist.isEmpty() || shippingDate == null) return;
        if (!"BASE-SEPOLIA".equals(buyer.get().getNetwork()) || !"BASE-SEPOLIA".equals(artist.get().getNetwork())) return;
        // 미등록 작가 주소나 기한을 시연용 상수로 대체하지 않는다.
        orders.save(new EscrowOrder(ticket.getId(), ticket.getProject().getId(), buyer.get().getAddress(),
                artist.get().getAddress(), payment.getTotalAmountUsdc().movePointRight(6).toBigIntegerExact(),
                shippingDate.atTime(23, 59, 59).atZone(ZoneId.of("Asia/Seoul")).toEpochSecond(), settings.startBlock(),
                settings.escrow(), settings.usdc()));
    }
}
