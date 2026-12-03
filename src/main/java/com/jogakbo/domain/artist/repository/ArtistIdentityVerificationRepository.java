package com.jogakbo.domain.artist.repository;

import com.jogakbo.domain.artist.entity.ArtistIdentityVerification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ArtistIdentityVerificationRepository extends JpaRepository<ArtistIdentityVerification, Long> {
    Optional<ArtistIdentityVerification> findByMemberId(Long memberId);
}
