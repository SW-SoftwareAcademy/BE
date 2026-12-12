package com.jogakbo.domain.review.repository;

import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.review.entity.Review;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReviewRepository extends Repository<Review, Long> {
    Optional<Review> findById(Long id);
    Optional<Review> findByParticipationId(Long participationId);
    String PUBLIC_REVIEW = """
            from Review r join r.participation t join t.project p join p.artist a join a.member m
            where r.hidden = false and p.status <> com.jogakbo.domain.project.entity.ProjectStatus.TAKEN_DOWN and
            """ + ArtistRepository.PUBLIC_ARTIST_OWNER;

    @EntityGraph(attributePaths = {"participation", "participation.project", "participation.project.artist"})
    @Query(value = "select r " + PUBLIC_REVIEW + " and a.id = :artistId and (:projectId is null or p.id = :projectId) order by r.createdAt desc, r.id desc",
            countQuery = "select count(r) " + PUBLIC_REVIEW + " and a.id = :artistId and (:projectId is null or p.id = :projectId)")
    Page<Review> findPublicPage(Long artistId, Long projectId, Pageable page);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r " + PUBLIC_REVIEW + " and r.id = :id")
    Optional<Review> findLockedPublicById(Long id);

    @Query("select r.goodsRating as goods, r.scheduleRating as schedule, r.communicationRating as communication, "
            + "count(r) as total " + PUBLIC_REVIEW + " and a.id = :artistId and (:projectId is null or p.id = :projectId) "
            + "group by r.goodsRating, r.scheduleRating, r.communicationRating")
    List<RatingCount> ratingCounts(Long artistId, Long projectId);

    @Query("select t.memberId as memberId, count(r) as total " + PUBLIC_REVIEW
            + " and t.memberId in :memberIds group by t.memberId")
    List<MemberCount> reviewCounts(Collection<Long> memberIds);

    @Query("""
            select t.memberId as memberId, count(distinct t.project.id) as total from Participation t
            where t.memberId in :memberIds and t.type = com.jogakbo.domain.participation.entity.Participation.Type.BOARDING
            and t.status not in (CANCELLED, EXPIRED, RECRUIT_FAILED)
            group by t.memberId
            """)
    List<MemberCount> participationCounts(Collection<Long> memberIds);

    interface RatingCount {
        String getGoods();
        String getSchedule();
        String getCommunication();
        long getTotal();
    }
    interface MemberCount {
        Long getMemberId();
        long getTotal();
    }
}
