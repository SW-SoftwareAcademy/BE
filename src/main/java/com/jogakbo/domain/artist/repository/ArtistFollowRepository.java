package com.jogakbo.domain.artist.repository;

import com.jogakbo.domain.artist.entity.ArtistFollow;
import org.springframework.data.repository.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ArtistFollowRepository extends Repository<ArtistFollow, Long> {
    List<ArtistFollow> findAllByMemberIdAndArtistIdIn(Long memberId, Collection<Long> artistIds);

    Optional<ArtistFollow> findByMemberIdAndArtistId(Long memberId, Long artistId);

    ArtistFollow save(ArtistFollow follow);

    void delete(ArtistFollow follow);
}
