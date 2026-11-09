package com.jogakbo.domain.auth.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Getter
@Entity
@Table(name = "member_agreements", uniqueConstraints =
        @UniqueConstraint(name = "uk_member_agreement", columnNames = {"memberId", "termsId"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberAgreement {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long memberId;
    @Column(nullable = false, length = 30)
    private String termsId;
    @Column(nullable = false, length = 100)
    private String acceptedVersion;
    @Column(nullable = false)
    private boolean agreed;
    @Column(nullable = false)
    private LocalDateTime recordedAt;

    public static MemberAgreement of(Long memberId, String termsId, String version, boolean agreed) {
        MemberAgreement agreement = new MemberAgreement();
        agreement.memberId = memberId;
        agreement.termsId = termsId;
        agreement.acceptedVersion = version;
        agreement.agreed = agreed;
        agreement.recordedAt = LocalDateTime.now();
        return agreement;
    }
}

