package com.jogakbo.domain.artist.repository;

import com.jogakbo.domain.artist.entity.Artist;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface ArtistRepository extends JpaRepository<Artist, Long>, JpaSpecificationExecutor<Artist> {
    String PUBLIC_ARTIST_OWNER = """
            m.role = com.jogakbo.domain.member.entity.MemberRole.USER
            and m.artistStatus = com.jogakbo.domain.member.entity.ArtistStatus.APPROVED
            and m.status = com.jogakbo.domain.member.entity.MemberStatus.ACTIVE
            """;

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Artist a join a.member m where a.id = :id and " + PUBLIC_ARTIST_OWNER)
    Optional<Artist> findLockedPublicById(Long id);

    @Query("select a from Artist a join a.member m where a.id = :id and " + PUBLIC_ARTIST_OWNER)
    Optional<Artist> findPublicById(Long id);

    Optional<Artist> findByMemberId(Long memberId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Artist a where a.member.id = :memberId")
    Optional<Artist> findLockedByMemberId(Long memberId);
    boolean existsByArtistNameIgnoreCase(String artistName);
    boolean existsByArtistNameIgnoreCaseAndMemberIdNot(String artistName, Long memberId);
}
