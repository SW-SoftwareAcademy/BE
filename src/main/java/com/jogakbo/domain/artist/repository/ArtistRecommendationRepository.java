package com.jogakbo.domain.artist.repository;

import com.jogakbo.domain.artist.dto.request.ArtistSearchRequest.Genre;
import com.jogakbo.domain.artist.service.ArtistRecommendationPolicy;
import com.jogakbo.domain.artist.service.ArtistRecommendationPolicy.History;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Map;
import static com.jogakbo.domain.artist.service.ArtistRecommendationPolicy.*;

@Repository
@RequiredArgsConstructor
public class ArtistRecommendationRepository {
    private final NamedParameterJdbcTemplate jdbc;

    public Context context(Long memberId) {
        if (memberId == null) return new Context(null, null, Map.of());
        var params = Map.<String, Object>of("memberId", memberId, "boardingWeight", BOARDING_WEIGHT,
                "followWeight", FOLLOW_WEIGHT, "likeWeight", LIKE_WEIGHT, "surveyWeight", SURVEY_WEIGHT);
        var members = jdbc.query("select member_type,country_code from members where id=:memberId", params,
                (rs, n) -> new MemberContext("FAN".equals(rs.getString(1)), rs.getString(2)));
        if (members.isEmpty()) return new Context(null, null, Map.of());
        var member = members.getFirst();
        List<History> history = member.fan() ? jdbc.query("""
                select a.id,a.genres,sum(h.weight) as weight from (
                    select p.artist_id,cast(:boardingWeight as decimal(19,0)) as weight from participations t join projects p on p.id=t.project_id
                    where t.member_id=:memberId and t.status not in ('CANCELLED','EXPIRED')
                    union all select f.artist_id,cast(:followWeight as decimal(19,0)) from artist_follows f where f.member_id=:memberId
                    union all select p.artist_id,cast(:likeWeight as decimal(19,0)) from likes l join projects p on p.id=l.target_id
                    where l.member_id=:memberId and l.target_type='PROJECT'
                    union all select p.artist_id,cast(:likeWeight as decimal(19,0)) from likes l join posts p on p.id=l.target_id
                    where l.member_id=:memberId and l.target_type='POST'
                    union all select s.artist_id,cast(:surveyWeight as decimal(19,0)) from survey_responses r join surveys s on s.id=r.survey_id
                    where r.member_id=:memberId
                ) h join artists a on a.id=h.artist_id group by a.id,a.genres
                """, params, (rs,n) -> new History(rs.getLong(1),rs.getString(2),rs.getLong(3))) : List.of();
        return new Context(member.fan() ? memberId : null, member.country(), ArtistRecommendationPolicy.taste(history));
    }

    private record MemberContext(boolean fan, String country) {}
    public record Context(Long fanId, String country, Map<Genre, Double> taste) {}
}
