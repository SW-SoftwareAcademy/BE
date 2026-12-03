package com.jogakbo.domain.artist.entity;

import com.jogakbo.global.common.BaseTimeEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 작가 본인확인. 진행 중 거래 ID와, 성공한 거래의 ID·암호화 성명·확인 시각만 보관한다. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "artist_identity_verifications",
        uniqueConstraints = @UniqueConstraint(name = "uk_identity_member", columnNames = "member_id"))
public class ArtistIdentityVerification extends BaseTimeEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long memberId;
    @Column(length = 40)
    private String pendingId;
    private LocalDateTime pendingExpiresAt;
    @Column(length = 40)
    private String verifiedId;
    @Column(length = 600)
    private String nameCiphertext;
    @Column(length = 32)
    private String nameIv;
    @Column(length = 20)
    private String encryptionKeyId;
    private LocalDateTime verifiedAt;

    public ArtistIdentityVerification(Long memberId) {
        this.memberId = memberId;
    }

    public void request(String verificationId, LocalDateTime expiresAt) {
        pendingId = verificationId;
        pendingExpiresAt = expiresAt;
    }

    public boolean hasOpenRequest(LocalDateTime now) {
        return pendingId != null && now.isBefore(pendingExpiresAt);
    }

    public void verify(String ciphertext, String iv, String keyId, LocalDateTime now) {
        verifiedId = pendingId;
        nameCiphertext = ciphertext;
        nameIv = iv;
        encryptionKeyId = keyId;
        verifiedAt = now;
        clearRequest();
    }

    public void clearRequest() {
        pendingId = null;
        pendingExpiresAt = null;
    }
}
