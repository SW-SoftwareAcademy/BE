package com.jogakbo.domain.web3.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 관리자가 운영 지갑으로 남긴 집화 확인 · 분쟁 판정 감사 기록. 거래를 보내기 직전에 저장한다. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "web3_operator_records", indexes = @Index(name = "idx_web3_operator_ticket", columnList = "participation_id"))
public class EscrowOperatorRecord {
    public enum Kind { SHIPMENT, RESOLUTION }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long participationId;
    @Column(nullable = false)
    private Long adminId;
    @Column(nullable = false, length = 20)
    private String kind;
    @Column(length = 100)
    private String carrier;
    @Column(length = 100)
    private String trackingNumber;
    private LocalDateTime pickedUpAt;
    private Boolean refundToBuyer;
    @Column(length = 500)
    private String reason;
    @Column(nullable = false, length = 66)
    private String txHash;
    @Column(nullable = false)
    private LocalDateTime createdAt;

    public static EscrowOperatorRecord shipment(Long participationId, Long adminId, String carrier, String trackingNumber,
                                                LocalDateTime pickedUpAt, String txHash) {
        var record = of(participationId, adminId, Kind.SHIPMENT, txHash);
        record.carrier = carrier;
        record.trackingNumber = trackingNumber;
        record.pickedUpAt = pickedUpAt;
        return record;
    }

    public static EscrowOperatorRecord resolution(Long participationId, Long adminId, boolean refundToBuyer, String reason,
                                                  String txHash) {
        var record = of(participationId, adminId, Kind.RESOLUTION, txHash);
        record.refundToBuyer = refundToBuyer;
        record.reason = reason;
        return record;
    }

    private static EscrowOperatorRecord of(Long participationId, Long adminId, Kind kind, String txHash) {
        var record = new EscrowOperatorRecord();
        record.participationId = participationId;
        record.adminId = adminId;
        record.kind = kind.name();
        record.txHash = txHash;
        record.createdAt = LocalDateTime.now();
        return record;
    }
}
