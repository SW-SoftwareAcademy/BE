package com.jogakbo.domain.auth.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

/** 미등록·비관리자 이메일의 관리자 로그인 시도. 원문 이메일은 보관하지 않는다. */
@Entity
@Table(name="admin_login_failures")
@Getter
@NoArgsConstructor(access=AccessLevel.PROTECTED)
public class AdminLoginFailure {
    @Id @Column(length=64, nullable=false) private String emailHash;
    @Column(nullable=false) private int failedAttempts;
    private LocalDateTime lockedUntil;

    public void reset() { failedAttempts=0; lockedUntil=null; }
    public int fail() { return ++failedAttempts; }
    public void lockUntil(LocalDateTime until) { lockedUntil=until; }
}
