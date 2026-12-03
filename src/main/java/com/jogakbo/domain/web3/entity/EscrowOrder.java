package com.jogakbo.domain.web3.entity;

import com.jogakbo.domain.web3.chain.EscrowAbi;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.math.BigInteger;
import java.time.LocalDateTime;

@Entity @Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "web3_escrow_orders", uniqueConstraints = {
        @UniqueConstraint(name = "uk_web3_participation", columnNames = "participation_id"),
        @UniqueConstraint(name = "uk_web3_order", columnNames = "order_id")})
public class EscrowOrder {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private Long participationId;
    @Column(nullable = false) private Long projectId;
    @Column(nullable = false, length = 66) private String orderId;
    @Column(nullable = false, length = 42) private String escrowAddress;
    @Column(nullable = false, length = 42) private String usdcAddress;
    @Column(nullable = false, length = 42) private String buyer;
    @Column(nullable = false, length = 42) private String artist;
    @Column(nullable = false, length = 78) private String amountUnits;
    @Column(nullable = false) private long shipDeadline;
    @Column(nullable = false, length = 20) private String state;
    @Column(nullable = false) private long nextBlock;
    private Long lastBlock;
    @Column(length = 66) private String lastBlockHash;
    private LocalDateTime releasedAt;
    @Column(length = 66) private String releaseTxHash;
    private LocalDateTime refundedAt;
    /** 구매자에게 챌린지를 낸 뒤 이벤트 확인 전까지 '처리 중'으로 보여 주는 정보. */
    @Column(length = 20) private String pendingKind;
    @Column(length = 100) private String pendingChallengeId;
    private LocalDateTime pendingAt;
    /** 운영 지갑이 보낸 createOrder 거래. 확정 전에 같은 주문을 다시 보내지 않기 위한 기록. */
    @Column(length = 66) private String createTxHash;
    private LocalDateTime createSubmittedAt;
    @Version private long version;

    public EscrowOrder(Long participationId, Long projectId, String buyer, String artist,
                       BigInteger amount, long shipDeadline, long fromBlock, String escrowAddress, String usdcAddress) {
        this.participationId = participationId;this.projectId = projectId;
        this.orderId = EscrowAbi.orderId(participationId);
        this.escrowAddress=EscrowAbi.address(escrowAddress);this.usdcAddress=EscrowAbi.address(usdcAddress);
        this.buyer = EscrowAbi.address(buyer);this.artist = EscrowAbi.address(artist);
        if (this.buyer.equals(this.artist) || amount.signum() <= 0 || amount.bitLength() > 256
                || shipDeadline <= 0 || fromBlock < 0) throw new IllegalArgumentException("Invalid escrow snapshot");
        amountUnits = amount.toString();this.shipDeadline = shipDeadline;nextBlock = fromBlock;state = "NONE";
    }
    public BigInteger amount() { return new BigInteger(amountUnits); }
    public void advance(String state) { this.state = state; }
    public void checkpoint(long number, String hash) { lastBlock=number;lastBlockHash=hash;nextBlock=Math.addExact(number,1); }
    public void released(LocalDateTime at, String hash) { releasedAt=at;releaseTxHash=hash;state="RELEASED"; }
    public void refunded(LocalDateTime at) { refundedAt=at;state="REFUNDED"; }
    public void pending(String kind, String challengeId, LocalDateTime at) { pendingKind=kind;pendingChallengeId=challengeId;pendingAt=at; }
    public void createSubmitted(String hash, LocalDateTime at) { createTxHash=hash;createSubmittedAt=at; }
    /** Web3 서버에 조건을 내준 시각. 그 서버가 createOrder 를 보내므로 거래 해시는 이 서버에 없다. */
    public void issued(LocalDateTime at) { createSubmittedAt=at; }
    /** createOrder 를 보냈거나 조건을 내준 적이 없고 체인 이벤트도 없는 주문. */
    public boolean unsent() { return createTxHash == null && createSubmittedAt == null && "NONE".equals(state); }
    /** 조건을 내줬지만 시간이 지나도 체인에 주문이 없을 때만, 호출자가 체인을 확인한 뒤 현재 기한으로 다시 낸다. */
    public void reissue(long shipDeadline) {
        if (createTxHash != null || !"NONE".equals(state) || shipDeadline <= 0) {
            throw new IllegalStateException("체인에 보낸 주문의 발송 기한은 바꿀 수 없습니다.");
        }
        this.shipDeadline = shipDeadline;
    }
    /** 계약에 고정되기 전의 발송 기한만 바꾼다. */
    public void reschedule(long shipDeadline) {
        if (!unsent() || shipDeadline <= 0) throw new IllegalStateException("체인에 보낸 주문의 발송 기한은 바꿀 수 없습니다.");
        this.shipDeadline = shipDeadline;
    }
}
