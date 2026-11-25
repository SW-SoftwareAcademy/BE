package com.jogakbo.domain.member.entity;

import com.jogakbo.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Embedded;
import com.jogakbo.domain.notification.entity.NotificationSettings;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import java.time.LocalDateTime;

@Getter
@Entity
@Table(
        name = "members",
        indexes = {
                @Index(name = "idx_members_email", columnList = "email"),
                @Index(name = "idx_members_nickname", columnList = "nickname")
        },
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_members_email", columnNames = "email"),
                @UniqueConstraint(name = "uk_members_google_subject", columnNames = "google_subject"),
                @UniqueConstraint(name = "uk_members_type_name", columnNames = {"memberType", "nameKey"})
        }
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Member extends BaseTimeEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MemberType memberType = MemberType.FAN;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private ArtistStatus artistStatus;

    @Column(nullable = false, length = 30)
    private String nameKey;
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private AgeGroup ageGroup;

    public void configureSignup(MemberType type, AgeGroup ageGroup) {
        this.memberType = type;
        this.ageGroup = ageGroup;
        this.artistStatus = type == MemberType.ARTIST ? ArtistStatus.NOT_SUBMITTED : null;
    }

    public void updateArtistStatus(ArtistStatus artistStatus) {
        this.artistStatus = artistStatus;
    }

    @Column(nullable = false)
    private int loginFailures;
    private LocalDateTime loginLockedUntil;
    private LocalDateTime passwordResetSentAt;

    public void recordPasswordResetSent(LocalDateTime now) { passwordResetSentAt = now; }

    public void recordLoginFailure() {
        loginFailures++;
    }

    public void lockLoginUntil(LocalDateTime lockedUntil) {
        loginLockedUntil = lockedUntil;
    }

    public void resetLoginFailures() {
        loginFailures = 0;
        loginLockedUntil = null;
    }

    public void changePassword(String encodedPassword) {
        this.password = encodedPassword;
        resetLoginFailures();
    }

    public void updateCountryCode(String countryCode) { this.countryCode = countryCode; }

    public void updateNickname(String nickname) {
        this.nickname = nickname;
        this.nameKey = java.text.Normalizer.normalize(nickname.trim(), java.text.Normalizer.Form.NFC)
                .toLowerCase(java.util.Locale.ROOT);
    }

    public void updateAgeGroup(AgeGroup ageGroup) {
        this.ageGroup = ageGroup;
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 254)
    private String email;

    @Column(length = 255)
    private String password;

    @Column(name = "google_subject", length = 255)
    private String googleSubject;

    @Column(nullable = false, length = 30)
    private String nickname;

    @Column(length = 64)
    private String profileImageKey;

    @Column(length = 36)
    private String activeSessionId;

    @Embedded
    private NotificationSettings notificationSettings = new NotificationSettings();

    public void updateProfileImage(String storageKey) {
        profileImageKey = storageKey;
    }

    public void updateActiveSession(String sessionId) {
        activeSessionId = sessionId;
    }

    public void withdraw() {
        status = MemberStatus.WITHDRAWN;
    }

    @Column(nullable = false)
    private boolean emailVerified;

    @Column(length = 2)
    private String countryCode;

    @Column(length = 10)
    private String preferredLanguage;

    @Column(length = 3, nullable = false)
    @ColumnDefault("'KRW'")
    private String displayCurrency = "KRW";

    public String getPreferredLanguage() {
        return preferredLanguage == null ? "ko" : preferredLanguage;
    }

    public void updatePreferredLanguage(String preferredLanguage) {
        this.preferredLanguage = preferredLanguage;
    }

    public void updateDisplayCurrency(String displayCurrency) {
        this.displayCurrency = displayCurrency;
    }

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MemberRole role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MemberStatus status;

    /** 기간제 정지의 종료 시각. 무기한 정지·정지 없음은 null이며 status로 구분한다. */
    private LocalDateTime suspendedUntil;

    /** 관리자 제재(정지·해제)마다 올라가는 버전. 회원 상세의 version·expectedVersion 비교에 쓴다. */
    @Column(nullable = false)
    @ColumnDefault("0")
    private long sanctionVersion;

    public void suspend(LocalDateTime until) {
        status = MemberStatus.SUSPENDED;
        suspendedUntil = until;
        sanctionVersion++;
    }

    public void liftSuspension() {
        status = MemberStatus.ACTIVE;
        suspendedUntil = null;
        sanctionVersion++;
    }

    public boolean suspensionExpired(LocalDateTime now) {
        return status == MemberStatus.SUSPENDED && suspendedUntil != null && !suspendedUntil.isAfter(now);
    }

    @Builder(access = AccessLevel.PRIVATE)
    private Member(
            String email,
            String password,
            String googleSubject,
            String nickname,
            String countryCode,
            String preferredLanguage
    ) {
        this.email = email;
        this.password = password;
        this.googleSubject = googleSubject;
        updateNickname(nickname);
        this.emailVerified = true;
        this.countryCode = countryCode;
        this.preferredLanguage = preferredLanguage;
        this.role = MemberRole.USER;
        this.status = MemberStatus.ACTIVE;
    }

    public static Member createLocal(
            String email,
            String encodedPassword,
            String nickname,
            String countryCode,
            String preferredLanguage
    ) {
        return Member.builder()
                .email(email)
                .password(encodedPassword)
                .nickname(nickname)
                .countryCode(countryCode)
                .preferredLanguage(preferredLanguage)
                .build();
    }

    public static Member createGoogle(
            String email,
            String googleSubject,
            String nickname,
            String preferredLanguage
    ) {
        return Member.builder()
                .email(email)
                .googleSubject(googleSubject)
                .nickname(nickname)
                .preferredLanguage(preferredLanguage)
                .build();
    }
}
