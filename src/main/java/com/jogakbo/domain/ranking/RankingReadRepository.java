package com.jogakbo.domain.ranking;

import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

interface RankingReadRepository extends Repository<Artist, Long> {
    String PUBLIC_ARTIST = ArtistRepository.PUBLIC_ARTIST_OWNER;
    String COUNTED_BOARDING = """
            t.type = BOARDING and t.status in (BOARDING, PAYMENT_PENDING, DEPARTURE_PENDING, PRODUCTION, SHIPPED, RECEIVED)
            """;

    @Query("""
            select a.id as targetId, fan.countryCode as countryCode, count(f.id) as metricValue
            from ArtistFollow f join Artist a on a.id = f.artistId
            join a.member m join Member fan on fan.id = f.memberId
            where f.createdAt >= :from and f.createdAt < :until
                and fan.role = USER and fan.memberType = FAN and fan.status = ACTIVE
                and (:onlyNew = false or (a.verified = true and a.verifiedAt >= :newSince and a.verifiedAt < :until))
                and
            """ + PUBLIC_ARTIST + " group by a.id, fan.countryCode")
    List<ScoreRow> artistFollows(LocalDateTime from, LocalDateTime until, boolean onlyNew, LocalDateTime newSince);

    @Query("""
            select a.id as targetId, t.countryCode as countryCode, sum(t.quantity) as metricValue
            from Participation t join t.project p join p.artist a join a.member m
            where p.failureDecisionPendingAt is null and p.fundingStartAt <= :now
                and (p.status in (PAYMENT, PRODUCTION, SHIPPED)
                    or (p.status = RECRUITING and p.fundingEndAt > :now))
                and
            """ + COUNTED_BOARDING + " and " + PUBLIC_ARTIST + " group by a.id, t.countryCode")
    List<ScoreRow> artistBoardings(LocalDateTime now);

    @Query("select a from Artist a join a.member m where a.id in :ids and " + PUBLIC_ARTIST)
    List<Artist> publicArtists(Collection<Long> ids);

    interface ScoreRow {
        long getTargetId();
        String getCountryCode();
        long getMetricValue();
    }
}
