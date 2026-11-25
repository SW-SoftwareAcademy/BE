package com.jogakbo.domain.post.repository;

import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.post.entity.ArtistPost;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Collection;
import java.util.List;

public interface ArtistPostRepository extends Repository<ArtistPost, Long> {
    String PUBLIC_POST = """
            from ArtistPost p join Artist a on a.id = p.artistId join a.member m
            where p.hidden = false and
            """ + ArtistRepository.PUBLIC_ARTIST_OWNER;
    String FOLLOWED_RECENT_POSTS = PUBLIC_POST + """
             and p.createdAt between :since and :now
             and exists (select 1 from ArtistFollow f where f.artistId = p.artistId and f.memberId = :memberId)
            """;

    ArtistPost save(ArtistPost post);
    Optional<ArtistPost> findById(Long id);
    List<ArtistPost> findAllByIdIn(Collection<Long> ids);
    Optional<ArtistPost> findByIdAndArtistId(Long id, Long artistId);

    @Query(value = "select p " + PUBLIC_POST + " and p.artistId = :artistId order by p.createdAt desc, p.id desc",
            countQuery = "select count(p) " + PUBLIC_POST + " and p.artistId = :artistId")
    Page<ArtistPost> findAllByArtistIdOrderByCreatedAtDescIdDesc(Long artistId, Pageable page);

    @Query("select p " + PUBLIC_POST + " and p.id = :id")
    Optional<ArtistPost> findPublicById(Long id);

    @Query("select p " + PUBLIC_POST + " and p.artistId = :artistId and p.linkedProjectId = :projectId"
            + " and p.linkType = 'PROJECT' order by p.createdAt desc, p.id desc")
    List<ArtistPost> findProjectUpdates(Long artistId, Long projectId, Pageable page);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p " + PUBLIC_POST + " and p.id = :id")
    Optional<ArtistPost> findLockedPublicById(Long id);

    @Query(value = "select p " + FOLLOWED_RECENT_POSTS + " order by p.createdAt desc, p.id desc",
            countQuery = "select count(p) " + FOLLOWED_RECENT_POSTS)
    Page<ArtistPost> findFollowedRecentPosts(Long memberId, LocalDateTime since, LocalDateTime now, Pageable page);
}
