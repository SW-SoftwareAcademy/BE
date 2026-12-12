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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

@Getter
@Entity
@Immutable
@Table(name = "payment_cards")
public class ParticipationCard {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long memberId;
    @Column(length = 20, nullable = false)
    private String brand;
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 4, nullable = false)
    private String last4;
    private LocalDateTime deletedAt;
    @Column(length = 255, nullable = false)
    private String billingKey;
    @Column(name = "is_default", nullable = false)
    @ColumnDefault("false")
    private boolean defaultCard;
    @Column(nullable = false)
    @ColumnDefault("CURRENT_TIMESTAMP(6)")
    private LocalDateTime createdAt;
}
