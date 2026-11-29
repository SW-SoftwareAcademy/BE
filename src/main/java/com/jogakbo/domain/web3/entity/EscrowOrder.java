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
}
