package com.jogakbo.domain.participation.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.Map;

/** 관리자 환불 처리(계좌 요청·이체 완료)의 Idempotency-Key 재응답 기록. */
@Getter
@Entity
@Table(name = "payment_refund_operations", uniqueConstraints = @UniqueConstraint(name = "uk_payment_refund_operation_key",
        columnNames = {"actor_id", "key_hash"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaymentRefundOperation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long refundId;
    @Column(name = "actor_id", nullable = false)
    private Long actorId;
    @Column(nullable = false, length = 30)
    private String action;
    @Column(name = "key_hash", nullable = false, length = 64)
    private String keyHash;
    @Column(nullable = false, length = 64)
    private String fingerprint;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private Map<String, Object> response;
    @Column(nullable = false)
    private LocalDateTime createdAt;

    public PaymentRefundOperation(Long refundId, Long actorId, String action, String keyHash, String fingerprint,
                                  Map<String, Object> response, LocalDateTime createdAt) {
        this.refundId = refundId;
        this.actorId = actorId;
        this.action = action;
        this.keyHash = keyHash;
        this.fingerprint = fingerprint;
        this.response = response;
        this.createdAt = createdAt;
    }
}
