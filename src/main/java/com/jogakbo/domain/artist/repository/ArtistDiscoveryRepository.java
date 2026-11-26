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
import com.jogakbo.domain.artist.dto.request.ArtistSearchRequest.Genre;
import static com.jogakbo.domain.artist.service.ArtistRecommendationPolicy.*;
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

    public Page<Long> search(ArtistSearchRequest request, LocalDateTime now, Pageable page,
                             ArtistRecommendationRepository.Context context, long seed) {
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
            case NEWEST -> "c.created_at desc, c.id desc";
            case RECOMMENDED -> recommendationOrder(params, now, context, seed);
        };
        return ids(" from (" + CATALOG + ") c" + where, order, params, page);
    }

    private String recommendationOrder(MapSqlParameterSource params, LocalDateTime now,
                                       ArtistRecommendationRepository.Context context, long seed) {
        timestamp(params, "recentSince", now.minusDays(RECENT_DAYS));
        params.addValue("activePoints", ACTIVE).addValue("soonPoints", SOON).addValue("postPoints", RECENT_POST)
                .addValue("popularityPoints", POPULARITY).addValue("newPoints", NEW_ARTIST)
                .addValue("countryActive", COUNTRY_ACTIVE).addValue("countryParticipants", COUNTRY_PARTICIPANTS)
                .addValue("countryTarget", COUNTRY_TARGET).addValue("dailyPoints", DAILY)
                .addValue("followPenalty", FOLLOW_PENALTY).addValue("shuffleMod", SHUFFLE_MODULUS)
                .addValue("shuffleMultiplier", SHUFFLE_MULTIPLIER).addValue("seed", seed);
        StringBuilder score = new StringBuilder("""
                (case when c.active_count > 0 then :activePoints else 0 end
                + case when exists (select 1 from projects p where p.artist_id=c.id and p.status='RECRUITING'
                  and p.failure_decision_pending_at is null and p.funding_start_at <= :now
                  and p.funding_end_at > :now and p.funding_end_at <= :soon) then :soonPoints else 0 end
                + case when c.latest_post >= :recentSince then :postPoints else 0 end
                + :popularityPoints * ln(1.0+c.follower_count) / coalesce(nullif((
                  select ln(1.0+max(a.follower_count)) from artists a join members m on m.id=a.member_id
                  where m.role='USER' and m.artist_status='APPROVED' and m.status='ACTIVE'),0),1)
                + case when c.new_at between :newSince and :now then :newPoints else 0 end
                + cast(:dailyPoints as double) * mod(mod(c.id,:shuffleMod)*:shuffleMultiplier+:seed,:shuffleMod) / (:shuffleMod-1)
                """);
        double maxTaste = context.taste().values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
        score.append(" + greatest(0.0");
        for (Genre genre : Genre.values()) {
            params.addValue("tasteGenre" + genre.name(), "," + genre.name() + ",")
                    .addValue("tastePoints" + genre.name(), maxTaste == 0 ? 0.0 : TASTE * context.taste().get(genre) / maxTaste);
            score.append(",case when locate(:tasteGenre").append(genre.name())
                    .append(",concat(',',coalesce(c.genres,''),',')) > 0 then :tastePoints")
                    .append(genre.name()).append(" else 0 end");
        }
        score.append(")");
        if (context.country() != null) {
            params.addValue("country", context.country());
            score.append(" + case when exists (select 1 from projects p join project_countries pc on pc.project_id=p.id")
                    .append(" where p.artist_id=c.id and pc.country_code=:country and ").append(ACTIVE_PROJECT)
                    .append(" ) then :countryActive else 0 end")
                    .append(" + :countryParticipants * least(1.0, coalesce((select sum(pc.participant_count) from projects p")
                    .append(" join project_countries pc on pc.project_id=p.id where p.artist_id=c.id and pc.country_code=:country and ")
                    .append(PUBLIC_PROJECT).append("),0) * 1.0 / :countryTarget)");
        }
        if (context.fanId() != null) {
            params.addValue("fanId", context.fanId());
            score.append(" - case when exists (select 1 from artist_follows f where f.artist_id=c.id and f.member_id=:fanId)")
                    .append(" then :followPenalty else 0 end");
        }
        return score.append(") desc, c.created_at desc, c.id desc").toString();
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
        timestamp(params, "newSince", now.minusDays(NEW_DAYS));
        timestamp(params, "soon", now.plusDays(SOON_DAYS));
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
