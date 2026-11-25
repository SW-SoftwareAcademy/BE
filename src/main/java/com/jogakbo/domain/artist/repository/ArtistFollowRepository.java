package com.jogakbo.domain.artist.repository;

import com.jogakbo.domain.artist.entity.ArtistFollow;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.repository.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ArtistFollowRepository extends Repository<ArtistFollow, Long> {
    @Query("""
            select f.memberId from ArtistFollow f, Member m
            where f.memberId = m.id and f.artistId = :artistId and f.notifyNewProject = true
              and m.notificationSettings.newProjectAlert = true and m.role = USER and m.status = ACTIVE
            """)
    List<Long> findNewProjectRecipientIds(Long artistId);

    List<ArtistFollow> findAllByMemberIdAndArtistIdIn(Long memberId, Collection<Long> artistIds);

    String PUBLIC_FOLLOWINGS = """
            from ArtistFollow f
            join Artist a on a.id = f.artistId
            join a.member m
            where f.memberId = :memberId and
            """ + ArtistRepository.PUBLIC_ARTIST_OWNER;

    Optional<ArtistFollow> findByMemberIdAndArtistId(Long memberId, Long artistId);

    ArtistFollow save(ArtistFollow follow);

    void delete(ArtistFollow follow);

    @Modifying
    @Query("""
            update ArtistFollow f set f.lastCheckedAt = :checkedAt
            where f.memberId = :memberId and f.artistId = :artistId
            and (f.lastCheckedAt is null or f.lastCheckedAt < :checkedAt)
            """)
    int markChecked(Long memberId, Long artistId, java.time.LocalDateTime checkedAt);

    @Query("select count(f) " + PUBLIC_FOLLOWINGS)
    long countPublicFollowings(Long memberId);
}
