package com.jogakbo.domain.project.entity;

import com.jogakbo.domain.member.entity.Member;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

@Getter
@Entity
@jakarta.persistence.EntityListeners(com.jogakbo.domain.translation.service.TranslationEntityListener.class)
@Table(name = "project_inquiries", uniqueConstraints =
        @UniqueConstraint(name = "uk_project_inquiry_writer_key", columnNames = {"member_id", "key_hash"}),
        indexes = {
        @Index(name = "idx_project_inquiries_created", columnList = "project_id,created_at,id"),
        @Index(name = "idx_project_inquiries_writer_created", columnList = "member_id,created_at,id"),
        @Index(name = "idx_project_inquiries_status_created", columnList = "status,created_at,id")})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProjectInquiry {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long projectId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member writer;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "is_secret", nullable = false)
    private boolean secret;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private Status status;

    @Column(columnDefinition = "TEXT")
    private String answerContent;
    private LocalDateTime answeredAt;
    private Long answeredBy;
    @Column(nullable = false)
    @ColumnDefault("0")
    private long version;
    @Column(length = 64)
    private String keyHash;
    @Column(length = 64)
    private String fingerprint;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public enum Status { WAITING, ANSWERED }

    public ProjectInquiry(Long projectId, Member writer, String content, boolean secret, String keyHash, String fingerprint) {
        this.projectId = projectId;
        this.writer = writer;
        this.content = content;
        this.secret = secret;
        this.keyHash = keyHash;
        this.fingerprint = fingerprint;
        this.status = Status.WAITING;
        this.createdAt = LocalDateTime.now();
    }

    public void answer(String content, Long artistMemberId) {
        this.answerContent = content;
        this.answeredBy = artistMemberId;
        this.answeredAt = LocalDateTime.now();
        this.status = Status.ANSWERED;
        this.version++;
    }
}
