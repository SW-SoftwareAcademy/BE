package com.jogakbo.domain.artist.repository;

import com.jogakbo.domain.artist.dto.request.ArtistSearchRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Calendar;
import java.util.TimeZone;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.stream.Collectors;

@Repository
public class ArtistDiscoveryRepository {
    private final NamedParameterJdbcTemplate jdbc;
    private final TimeZone jdbcTimeZone;

    public ArtistDiscoveryRepository(NamedParameterJdbcTemplate jdbc,
                                    @Value("${spring.jpa.properties.hibernate.jdbc.time_zone:Asia/Seoul}") String timeZone) {
        this.jdbc = jdbc;
        this.jdbcTimeZone = TimeZone.getTimeZone(java.time.ZoneId.of(timeZone));
    }

    // 발행 전·내려간 배와 목표 미달 결정 대기는 활동 집계에서 제외합니다.
    private static final String PUBLIC_PROJECT = """
            p.funding_start_at <= :now and p.status in ('RECRUITING','PAYMENT','PRODUCTION','SHIPPED','FAILED')
            """;
    private static final String ACTIVE_PROJECT = """
            p.failure_decision_pending_at is null and p.funding_start_at <= :now
            and ((p.status = 'RECRUITING' and p.funding_end_at > :now) or p.status in ('PAYMENT','PRODUCTION'))
            """;
    private static final String CATALOG = """
            select a.id, a.artist_name, a.romanized_name, a.genres, a.created_at, a.follower_count,
                   coalesce(a.verified_at, a.created_at) as new_at,
                   (select count(*) from projects p where p.artist_id = a.id and
            """ + ACTIVE_PROJECT + """
                   ) as active_count,
                   (select max(t.created_at) from posts t where t.hidden = false and t.artist_id = a.id and t.created_at <= :postCutoff) as latest_post
            from artists a join members m on m.id = a.member_id
            where m.role = 'USER' and m.artist_status = 'APPROVED' and m.status = 'ACTIVE'
            """;

    public Page<Long> search(ArtistSearchRequest request, LocalDateTime now, Pageable page) {
        var params = parameters(now);
        StringBuilder where = new StringBuilder(" where 1=1");
        if (!request.keyword().isEmpty()) {
            params.addValue("term", request.keyword().toLowerCase(java.util.Locale.ROOT));
            where.append("""
                     and (locate(:term, lower(c.artist_name)) > 0 or locate(:term, lower(coalesce(c.romanized_name,''))) > 0
                     or exists (select 1 from posts t where t.hidden = false and t.artist_id = c.id and t.created_at <= :postCutoff
                                and locate(:term, lower(t.content)) > 0)
                     or exists (select 1 from projects p where p.artist_id = c.id and
                    """).append(PUBLIC_PROJECT).append("""
                                and locate(:term, lower(p.title)) > 0)
                     or exists (select 1 from surveys s where s.artist_id = c.id and s.created_at <= :now
                                and locate(:term, lower(s.title)) > 0))
                    """);
        }
        if (!request.genres().isEmpty()) {
            where.append(" and (");
            for (int i = 0; i < request.genres().size(); i++) {
                if (i > 0) where.append(" or ");
                params.addValue("genre" + i, "," + request.genres().get(i).name() + ",");
                where.append("locate(:genre").append(i).append(", concat(',',coalesce(c.genres,''),',')) > 0");
            }
            where.append(")");
        }
        if (!request.activityStatuses().isEmpty()) {
            where.append(" and (");
            for (int i = 0; i < request.activityStatuses().size(); i++) {
                if (i > 0) where.append(" or ");
                where.append(switch (request.activityStatuses().get(i)) {
                    case HAS_ACTIVE_PROJECT -> "c.active_count > 0";
                    case NEW_ARTIST -> "c.new_at between :newSince and :now";
                    case DEPARTING_SOON -> """
                            exists (select 1 from projects p where p.artist_id = c.id and p.status = 'RECRUITING'
                            and p.failure_decision_pending_at is null and p.funding_start_at <= :now
                            and p.funding_end_at > :now and p.funding_end_at <= :soon)
                            """;
                });
            }
            where.append(")");
        }
        if (!request.goodsTypes().isEmpty()) {
            params.addValue("goods", request.goodsTypes().stream().map(Enum::name).toList());
            where.append(" and (exists (select 1 from projects p where p.artist_id = c.id and ")
                    .append(PUBLIC_PROJECT).append("""
                            and p.goods_type in (:goods))
                            or exists (select 1 from surveys s where s.artist_id = c.id and s.status = 'OPEN'
                            and s.created_at <= :now and s.deadline > :now and s.goods_type in (:goods)))
                            """);
        }
        String order = switch (request.sort()) {
            case FOLLOWERS -> "c.follower_count desc, c.created_at desc, c.id desc";
            case ACTIVE_PROJECTS -> "c.active_count desc, c.created_at desc, c.id desc";
            case RECOMMENDED, NEWEST -> "c.created_at desc, c.id desc";
        };
        return ids(" from (" + CATALOG + ") c" + where, order, params, page);
    }

    public Page<Long> followings(Long memberId, LocalDateTime now, Pageable page) {
        return ids(" from (" + CATALOG + ") c join artist_follows f on f.artist_id=c.id where f.member_id=:memberId",
                "coalesce(c.latest_post,f.created_at) desc, f.created_at desc, f.id desc",
                parameters(now).addValue("memberId", memberId), page);
    }

    public Map<Long, Metrics> metrics(Collection<Long> ids, LocalDateTime now) {
        if (ids.isEmpty()) return Map.of();
        return jdbc.query("select c.id,c.active_count,c.latest_post from (" + CATALOG + ") c where c.id in (:ids)",
                parameters(now).addValue("ids", ids), (rs, row) -> {
                    Timestamp latest = rs.getTimestamp("latest_post", Calendar.getInstance(jdbcTimeZone));
                    return Map.entry(rs.getLong("id"), new Metrics(rs.getInt("active_count"),
                            latest == null ? null : latest.toLocalDateTime()));
                })
                .stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public List<Long> previewPostIds(Collection<Long> ids, LocalDateTime now) {
        if (ids.isEmpty()) return List.of();
        return jdbc.queryForList("""
                select id from (
                    select id,artist_id,created_at,row_number() over(partition by artist_id order by created_at desc,id desc) as preview_rank
                    from posts where hidden = false and artist_id in (:ids) and created_at <= :postCutoff and image_urls is not null and length(image_urls) > 2
                ) ranked where preview_rank <= 3 order by created_at desc,id desc
                """, parameters(now).addValue("ids", ids), Long.class);
    }

    private Page<Long> ids(String from, String order, MapSqlParameterSource params, Pageable page) {
        Long total = jdbc.queryForObject("select count(*)" + from, params, Long.class);
        params.addValue("limit", page.getPageSize()).addValue("offset", page.getOffset());
        List<Long> content = jdbc.queryForList("select c.id" + from + " order by " + order
                + " limit :limit offset :offset", params, Long.class);
        return new PageImpl<>(content, page, total == null ? 0 : total);
    }

    private MapSqlParameterSource parameters(LocalDateTime now) {
        var params = new MapSqlParameterSource();
        timestamp(params, "now", now);
        timestamp(params, "newSince", now.minusDays(30));
        timestamp(params, "soon", now.plusDays(3));
        timestamp(params, "postCutoff", now.truncatedTo(java.time.temporal.ChronoUnit.SECONDS).plusSeconds(1));
        return params;
    }

    // JPA의 Calendar 기반 TIMESTAMP 바인딩/추출과 맞춰 UTC JVM에서도 동일한 데이터를 조회합니다.
    private void timestamp(MapSqlParameterSource params, String name, LocalDateTime value) {
        Calendar calendar = Calendar.getInstance(jdbcTimeZone);
        calendar.setTime(Timestamp.valueOf(value));
        params.addValue(name, calendar, Types.TIMESTAMP);
    }

    public record Metrics(int activeProjectCount, LocalDateTime latestPostAt) {}
}
