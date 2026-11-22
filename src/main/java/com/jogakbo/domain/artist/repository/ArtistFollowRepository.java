package com.jogakbo.domain.artist.repository;

import com.jogakbo.domain.artist.dto.response.FollowedArtistResponse;
import com.jogakbo.domain.artist.entity.ArtistFollow;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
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

    @Query(value = """
            select new com.jogakbo.domain.artist.dto.response.FollowedArtistResponse(
                a.id, a.artistName, a.verified, a.profileImageUrl,
                case when f.notifyNewProject = true or f.notifyProductionUpdate = true then true else false end
            )
            """ + PUBLIC_FOLLOWINGS + " order by f.createdAt desc, f.id desc",
            countQuery = "select count(f) " + PUBLIC_FOLLOWINGS)
    Page<FollowedArtistResponse> findPublicFollowings(Long memberId, Pageable pageable);

    @Query("select count(f) " + PUBLIC_FOLLOWINGS)
    long countPublicFollowings(Long memberId);
}
