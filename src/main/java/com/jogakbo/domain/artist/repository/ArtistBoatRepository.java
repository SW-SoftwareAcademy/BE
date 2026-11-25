package com.jogakbo.domain.artist.repository;

import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.repository.ProjectRepository.FeedRow;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.time.LocalDateTime;

public interface ArtistBoatRepository extends Repository<Project, Long> {
    String FEED = """
            select p.id as id, 'PROJECT' as kind, p.funding_end_at as ordering
            from projects p where p.artist_id = :artistId and p.funding_start_at <= :now
            and p.status in ('RECRUITING','PAYMENT','PRODUCTION','SHIPPED','FAILED')
            and (:filter = 'ALL'
                 or (:filter = 'UPCOMING' and p.failure_decision_pending_at is null
                     and (p.status = 'RECRUITING' or (p.status = 'PAYMENT' and p.payment_completed_at is null)))
                 or (:filter = 'SAILING' and p.failure_decision_pending_at is null
                     and (p.status = 'PRODUCTION' or (p.status = 'PAYMENT' and p.payment_completed_at is not null)))
                 or (:filter = 'COMPLETED' and (p.status in ('SHIPPED','FAILED') or p.failure_decision_pending_at is not null)))
            union all
            select s.id as id, 'SURVEY' as kind, s.deadline as ordering
            from surveys s where s.artist_id = :artistId and :filter in ('ALL','SURVEY')
            and s.status = 'OPEN' and s.created_at <= :now and s.deadline > :now
            """;

    @Query(value = "select id,kind from (" + FEED + ") feed order by ordering asc,id desc,kind",
            countQuery = "select count(*) from (" + FEED + ") feed", nativeQuery = true)
    Page<FeedRow> findBoats(Long artistId, String filter, LocalDateTime now, Pageable pageable);
}
