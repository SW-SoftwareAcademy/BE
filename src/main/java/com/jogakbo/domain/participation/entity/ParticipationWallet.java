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
    @ColumnDefault("CURRENT_TIMESTAMP")
    private LocalDateTime createdAt;
}
