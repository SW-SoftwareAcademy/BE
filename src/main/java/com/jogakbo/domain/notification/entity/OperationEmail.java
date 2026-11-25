package com.jogakbo.domain.notification.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/** 운영 조치 이메일의 발송 기록(outbox). 수신 주소는 저장하지 않고 발송 시점에 회원 이메일을 읽는다. */
@Entity
@Getter
@Table(name = "operation_emails", indexes = @Index(name = "ix_operation_emails_status", columnList = "status,created_at,id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OperationEmail {
    public enum Status { QUEUED, SENT, FAILED }
    public static final int MAX_ATTEMPTS = 3;

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, updatable = false)
    private Long memberId;
    @Column(nullable = false, updatable = false, length = 40)
    private String purpose;
    @Column(nullable = false, updatable = false)
    private Long sourceId;
    @Column(nullable = false, updatable = false, length = 200)
    private String subject;
    @Column(nullable = false, updatable = false, length = 2000)
    private String body;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private Status status;
    @Column(nullable = false)
    private int attempts;
    @Column(length = 255)
    private String lastError;
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;
    private LocalDateTime sentAt;

    public OperationEmail(Long memberId, String purpose, Long sourceId, String subject, String body, LocalDateTime now) {
        this.memberId = memberId;
        this.purpose = purpose;
        this.sourceId = sourceId;
        this.subject = subject;
        this.body = body.length() <= 2000 ? body : body.substring(0, 2000);
        this.status = Status.QUEUED;
        this.createdAt = now;
    }

    public boolean sendable() {
        return status != Status.SENT && attempts < MAX_ATTEMPTS;
    }

    public void sent(LocalDateTime now) {
        attempts++;
        status = Status.SENT;
        sentAt = now;
        lastError = null;
    }

    public void failed(String error) {
        attempts++;
        status = Status.FAILED;
        lastError = error == null ? "UNKNOWN" : (error.length() <= 255 ? error : error.substring(0, 255));
    }
}
