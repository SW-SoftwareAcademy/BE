package com.jogakbo.domain.project.repository;

import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.Collection;
import java.util.Optional;
import java.util.List;
import java.time.LocalDateTime;

public interface ProjectRepository extends Repository<Project, Long>, JpaSpecificationExecutor<Project> {
    long count();

    @Query("select p.id from Project p where p.artist.id = :artistId and p.status in :statuses order by p.id")
    List<Long> findModerationCandidates(Long artistId, Collection<ProjectStatus> statuses);

    Project save(Project project);

    Optional<Project> findByArtistIdAndRegistrationKey(Long artistId, String registrationKey);

    @EntityGraph(attributePaths = "artist")
    Optional<Project> findById(Long id);

    @EntityGraph(attributePaths = "artist")
    List<Project> findAllByIdIn(Collection<Long> ids);

    @EntityGraph(attributePaths = "artist")
    List<Project> findAllByIdInAndStatusIn(Collection<Long> ids, Collection<ProjectStatus> statuses);

    String PUBLIC_FEED = """
            select p.id as id, 'PROJECT' as kind,
              case when p.status='RECRUITING' and p.funding_end_at>:now then p.funding_end_at
                   when p.status='PAYMENT' and p.payment_completed_at is null and p.payment_deadline>:now then p.payment_deadline end as ordering,
              p.created_at as published
            from projects p join artists a on a.id = p.artist_id
            where (:term = '' or locate(:term, lower(p.title)) > 0 or locate(:term, lower(a.artist_name)) > 0)
              and :includeProjects = true and p.status in ('RECRUITING', 'PAYMENT', 'PRODUCTION', 'SHIPPED', 'FAILED')
                and (:countryCode is null or exists (select 1 from project_countries c
                    where c.project_id = p.id and c.country_code = :countryCode))
            union all
            select s.id as id, 'SURVEY' as kind, s.deadline as ordering, s.created_at as published
            from surveys s join artists a on a.id = s.artist_id where s.status = 'OPEN' and s.deadline > :now
                and (:term = '' or locate(:term, lower(s.title)) > 0 or locate(:term, lower(a.artist_name)) > 0)
            """;

    @Query(value = "select id, kind from (" + PUBLIC_FEED + ") feed order by case when :sort='DEADLINE' and ordering is null then 1 else 0 end, case when :sort = 'LATEST' then published end desc, case when :sort = 'DEADLINE' then ordering end asc, published desc, id desc, kind",
            countQuery = "select count(*) from (" + PUBLIC_FEED + ") feed", nativeQuery = true)
    Page<FeedRow> findPublicFeed(boolean includeProjects, String countryCode, LocalDateTime now, String sort, String term, Pageable pageable);

    String FOLLOWED_PUBLIC_ARTISTS = """
            join artist_follows f on f.artist_id = item.artist_id
            join artists a on a.id = item.artist_id
            join members m on m.id = a.member_id
            where f.member_id = :memberId and m.role = 'USER' and m.artist_status = 'APPROVED' and m.status = 'ACTIVE'
            """;
    String FOLLOWED_OPEN_FEED = """
            select item.id as id, 'PROJECT' as kind, item.funding_end_at as ordering
            from projects item
            """ + FOLLOWED_PUBLIC_ARTISTS + """
              and item.status = 'RECRUITING' and item.funding_start_at <= :now and item.funding_end_at > :now
              and item.failure_decision_pending_at is null
            union all
            select item.id as id, 'SURVEY' as kind, item.deadline as ordering
            from surveys item
            """ + FOLLOWED_PUBLIC_ARTISTS + """
              and item.status = 'OPEN' and item.deadline > :now
            """;

    @Query(value = "select id, kind from (" + FOLLOWED_OPEN_FEED + ") feed order by ordering asc, id desc, kind",
            countQuery = "select count(*) from (" + FOLLOWED_OPEN_FEED + ") feed", nativeQuery = true)
    Page<FeedRow> findFollowedOpenFeed(Long memberId, LocalDateTime now, Pageable pageable);

    String STUDIO_SURVEYS = """
            from surveys s join artists a on s.artist_id = a.id
            where ((:closedSurveys = false and s.status = 'OPEN' and s.deadline > :now)
                    or (:closedSurveys = true and (s.status <> 'OPEN' or s.deadline <= :now)))
                and (:artistId is null or s.artist_id = :artistId)
                and (:goodsType is null or s.goods_type = :goodsType)
                and (:term = '' or locate(:term, lower(s.title)) > 0
                    or (:artistId is null and locate(:term, lower(a.artist_name)) > 0))
            """;
    String STUDIO_FEED = """
            select p.id as id, 'PROJECT' as kind, p.created_at as ordering
            from projects p join artists a on p.artist_id = a.id
            where :includeProjects = true and p.status in ('RECRUITING', 'PAYMENT', 'PRODUCTION', 'SHIPPED', 'FAILED', 'TAKEN_DOWN')
                and (:artistId is null or p.artist_id = :artistId)
                and (:goodsType is null or p.goods_type = :goodsType)
                and (:term = '' or locate(:term, lower(p.title)) > 0
                    or (:artistId is null and locate(:term, lower(a.artist_name)) > 0))
            union all
            select s.id as id, 'SURVEY' as kind, s.created_at as ordering
            """ + STUDIO_SURVEYS;

    @Query(value = "select id, kind from (" + STUDIO_FEED + ") feed order by ordering desc, id desc, kind",
            countQuery = "select count(*) from (" + STUDIO_FEED + ") feed", nativeQuery = true)
    Page<FeedRow> findStudioFeed(boolean includeProjects, boolean closedSurveys, Long artistId, String goodsType, String term,
                                 LocalDateTime now, Pageable pageable);

    @Query(value = "select count(*) " + STUDIO_SURVEYS, nativeQuery = true)
    long countStudioSurveys(boolean closedSurveys, Long artistId, String goodsType, String term, LocalDateTime now);

    interface FeedRow {
        Long getId();
        String getKind();

        default boolean isSurvey() { return "SURVEY".equals(getKind()); }
    }

    @EntityGraph(attributePaths = "artist")
    Optional<Project> findByIdAndArtistId(Long id, Long artistId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Project p where p.id = :id and p.artist.id = :artistId")
    Optional<Project> findLockedByIdAndArtistId(Long id, Long artistId);

    @EntityGraph(attributePaths = "artist")
    @Query("""
            select p from Project p
            where ((:filter = 'CLOSED' and (p.status in (PRODUCTION, SHIPPED, FAILED)
                        or (p.status = PAYMENT and p.paymentCompletedAt is not null)))
                    or (:filter = 'RECRUITING' and p.status = RECRUITING)
                    or (:filter = 'PAYMENT' and p.status = PAYMENT and p.paymentCompletedAt is null)
                    or (:filter = 'PRODUCTION' and p.status = PRODUCTION)
                    or (:filter = 'SHIPPED' and p.status = SHIPPED))
                and (:countryCode is null or exists (
                    select 1 from ProjectCountry c where c.projectId = p.id and c.countryCode = :countryCode))
                and (:term = '' or locate(:term, lower(p.title)) > 0 or locate(:term, lower(p.artist.artistName)) > 0)
            order by case when :sort='DEADLINE' then case
                       when p.status=RECRUITING and p.fundingEndAt>:now then 0
                       when p.status=PAYMENT and p.paymentCompletedAt is null and p.paymentDeadline>:now then 0 else 1 end end,
                     case when :sort = 'LATEST' then p.createdAt end desc,
                     case when :sort='DEADLINE' then case
                       when p.status=RECRUITING and p.fundingEndAt>:now then p.fundingEndAt
                       when p.status=PAYMENT and p.paymentCompletedAt is null and p.paymentDeadline>:now then p.paymentDeadline end end asc,
                     p.createdAt desc, p.id desc
            """)
    Page<Project> findPublicProjects(String filter, String countryCode, String sort, String term, LocalDateTime now, Pageable pageable);

    @EntityGraph(attributePaths = "artist")
    Optional<Project> findByIdAndStatusIn(Long id, Collection<ProjectStatus> statuses);

    @Query("""
            select p.id from Project p where p.id > :afterId
                and ((p.status = com.jogakbo.domain.project.entity.ProjectStatus.RECRUITING and p.fundingEndAt <= :now)
                    or (p.status = com.jogakbo.domain.project.entity.ProjectStatus.PAYMENT
                        and p.paymentCompletedAt is null))
                order by p.id
            """)
    List<Long> findLifecycleCandidates(long afterId, LocalDateTime now, Pageable pageable);

    boolean existsByIdAndStatusIn(Long id, Collection<ProjectStatus> statuses);

    long countByArtistIdAndStatusIn(Long artistId, Collection<ProjectStatus> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Project p where p.id = :id and p.status in :statuses")
    Optional<Project> findLockedByIdAndStatusIn(Long id, Collection<ProjectStatus> statuses);
}
