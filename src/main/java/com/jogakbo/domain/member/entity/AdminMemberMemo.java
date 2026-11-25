package com.jogakbo.domain.member.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 관리자끼리만 보는 회원 메모. 기존 메모를 덮어쓰지 않고 추가만 한다. */
@Entity
@Getter
@Table(name = "admin_member_memos",
        indexes = @Index(name = "ix_admin_member_memos_member", columnList = "member_id,created_at,id"),
        uniqueConstraints = @UniqueConstraint(name = "uk_admin_member_memos_author_key", columnNames = {"author_id", "key_hash"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AdminMemberMemo {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "member_id", nullable = false, updatable = false)
    private Long memberId;
    @Column(name = "author_id", nullable = false, updatable = false)
    private Long authorId;
    @Column(nullable = false, updatable = false, length = 2000)
    private String content;
    @Column(name = "key_hash", updatable = false, length = 64)
    private String keyHash;
    @Column(nullable = false, updatable = false, length = 64)
    private String fingerprint;
    private Long auditLogId;
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public AdminMemberMemo(Long memberId, Long authorId, String content, String keyHash, String fingerprint, LocalDateTime now) {
        this.memberId = memberId;
        this.authorId = authorId;
        this.content = content;
        this.keyHash = keyHash;
        this.fingerprint = fingerprint;
        this.createdAt = now;
    }

    public void recordAudit(Long auditLogId) { this.auditLogId = auditLogId; }
}
