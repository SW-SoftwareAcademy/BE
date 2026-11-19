package com.jogakbo.domain.artist.repository;

import com.jogakbo.domain.artist.entity.ArtistRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ArtistRequestRepository extends JpaRepository<ArtistRequest, Long> {
    boolean existsByMemberIdAndTypeAndStatus(Long memberId, ArtistRequest.Type type, ArtistRequest.Status status);

    Optional<ArtistRequest> findFirstByMemberIdAndTypeOrderByIdDesc(Long memberId, ArtistRequest.Type type);
}
