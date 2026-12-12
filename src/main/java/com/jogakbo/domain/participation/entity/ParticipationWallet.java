package com.jogakbo.domain.participation.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Entity
@Immutable
@Table(name = "wallets")
public class ParticipationWallet {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true)
    private Long memberId;
    @Column(precision = 18, scale = 6, nullable = false)
    private BigDecimal balanceUsdc;
    @Column(nullable = false, unique = true, length = 100)
    private String address;
    @Column(nullable = false, length = 50)
    private String network;
    @Column(length = 255)
    private String passkeyCredentialId;
    @Column(columnDefinition = "TEXT")
    private String passkeyPublicKey;
    @Column(nullable = false)
    @ColumnDefault("CURRENT_TIMESTAMP(6)")
    private LocalDateTime createdAt;

    protected ParticipationWallet() {}

    /** Circle 지갑을 회원에게 처음 묶는다. 이미 있는 행은 바꾸지 않는다(@Immutable). */
    public static ParticipationWallet bind(Long memberId, String address, String network) {
        var wallet = new ParticipationWallet();
        wallet.memberId = memberId;
        wallet.address = address;
        wallet.network = network;
        wallet.balanceUsdc = BigDecimal.ZERO.setScale(6);
        wallet.createdAt = LocalDateTime.now();
        return wallet;
    }
}
