package com.jogakbo.domain.notification.entity;

import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "push_devices", uniqueConstraints = {
        @UniqueConstraint(name = "uk_push_devices_session", columnNames = "session_id"),
        @UniqueConstraint(name = "uk_push_devices_token", columnNames = "token_key")
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PushDevice extends BaseTimeEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @Column(length = 36)
    private String sessionId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private Platform platform;

    @Column(nullable = false, length = 512)
    private String pushToken;

    @Column(nullable = false, length = 32)
    private byte[] tokenKey;

    public PushDevice(Member member, String sessionId, Platform platform, String pushToken,
                      byte[] tokenKey) {
        register(member, sessionId, platform, pushToken, tokenKey);
    }

    public void register(Member member, String sessionId, Platform platform, String pushToken,
                         byte[] tokenKey) {
        this.member = member;
        this.sessionId = sessionId;
        this.platform = platform;
        this.pushToken = pushToken;
        this.tokenKey = tokenKey;
    }

    public boolean belongsToSession(String sessionId) {
        return sessionId.equals(this.sessionId);
    }

    public enum Platform {
        IOS, ANDROID, WEB
    }
}
