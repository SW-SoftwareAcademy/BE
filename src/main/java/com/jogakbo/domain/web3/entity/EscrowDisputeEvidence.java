package com.jogakbo.domain.web3.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 분쟁 증빙. 체인에 올리지 않는다. 사진은 비공개 저장소 key 만 보관하고 files 행을 만들지 않아
 * 공개 파일 API 로는 열리지 않는다.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "web3_dispute_evidence",
        uniqueConstraints = @UniqueConstraint(name = "uk_web3_evidence", columnNames = "evidence_id"),
        indexes = @Index(name = "idx_web3_evidence_ticket", columnList = "participation_id"))
public class EscrowDisputeEvidence {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 36)
    private String evidenceId;
    @Column(nullable = false)
    private Long participationId;
    @Column(nullable = false)
    private Long memberId;
    @Column(nullable = false, length = 100)
    private String challengeId;
    @Column(nullable = false, length = 1000)
    private String description;
    /** 저장소 key 를 쉼표로 이은 값(최대 5개). */
    @Column(nullable = false, length = 400)
    private String photoKeys;
    @Column(nullable = false)
    private LocalDateTime createdAt;

    public EscrowDisputeEvidence(String evidenceId, Long participationId, Long memberId, String challengeId,
                                 String description, String photoKeys, LocalDateTime createdAt) {
        this.evidenceId = evidenceId;
        this.participationId = participationId;
        this.memberId = memberId;
        this.challengeId = challengeId;
        this.description = description;
        this.photoKeys = photoKeys;
        this.createdAt = createdAt;
    }
}
