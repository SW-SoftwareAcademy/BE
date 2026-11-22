package com.jogakbo.domain.ranking.service;

import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.entity.ArtistFollow;
import com.jogakbo.domain.artist.repository.ArtistFollowRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.ranking.dto.response.RankingResponses;
import com.jogakbo.domain.ranking.entity.RankingMode;
import com.jogakbo.domain.ranking.repository.RankingReadRepository;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import static com.jogakbo.domain.ranking.service.RankingSnapshots.ALL;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class RankingService {
    private static final Set<String> COUNTRIES = Locale.getISOCountries(Locale.IsoCountryCode.PART1_ALPHA2);
    private final RankingReadRepository scores;
    private final RankingSnapshots snapshots;
    private final MemberRepository members;
    private final ArtistFollowRepository follows;

    public RankingResponses.Artists artists(Long memberId, RankingMode mode, String countryCode, int size) {
        String requested = requestedCountry(memberId, countryCode);
        Instant now = Instant.now();
        var window = RankingWindow.forMode(mode, now);
        var snapshot = snapshot(mode, window, RankingWindow.localTime(now));
        var selection = snapshot.select(requested, size, scores::publicArtists, Artist::getId);
        Set<Long> following = followedArtists(memberId, selection);
        var rankings = selection.rankings().stream().map(row -> new RankingResponses.ArtistRank(
                row.rank(), row.changeType(), row.changeValue(),
                RankingResponses.ArtistCard.from(row.target()), row.score().value(),
                following.contains(row.score().targetId()))).toList();
        return new RankingResponses.Artists(mode, requested, selection.country(), !requested.equals(selection.country()),
                window.start(), window.endExclusive().minusDays(1), rankings);
    }

    public RankingResponses.Projects projects(Long memberId, RankingMode mode, String countryCode, int size) {
        String requested = requestedCountry(memberId, countryCode);
        Instant now = Instant.now();
        LocalDateTime localNow = RankingWindow.localTime(now);
        var snapshot = snapshot(mode, RankingWindow.forMode(mode, now), localNow);
        var selection = snapshot.select(requested, size, ids -> scores.openProjects(ids, localNow), Project::getId);
        var rankings = selection.rankings().stream().map(row -> new RankingResponses.ProjectRank(
                row.rank(), row.changeType(), row.changeValue(),
                RankingResponses.ProjectCard.from(row.target()))).toList();
        return new RankingResponses.Projects(mode, requested, selection.country(), !requested.equals(selection.country()), rankings);
    }

    public void refresh(RankingMode mode) {
        Instant now = Instant.now();
        snapshot(mode, RankingWindow.forMode(mode, now), RankingWindow.localTime(now));
    }

    private RankingSnapshots.Snapshot snapshot(RankingMode mode, RankingWindow window, LocalDateTime now) {
        return snapshots.current(mode, window, () -> switch (mode) {
            case BOARDING -> scores.artistBoardings(now);
            case FOLLOWER_GROWTH, NEW_ARTIST -> scores.artistFollows(window.from(), window.until(),
                    mode == RankingMode.NEW_ARTIST, RankingWindow.timestamp(window.endExclusive().minusDays(30)));
            case REALTIME, WEEKLY, MONTHLY -> scores.projectBoardings(
                    now, mode == RankingMode.REALTIME, window.from(), window.until());
        });
    }

    private String requestedCountry(Long memberId, String countryCode) {
        if (countryCode == null) {
            return memberId == null ? ALL : members.findById(memberId).map(Member::getCountryCode)
                    .filter(COUNTRIES::contains).orElse(ALL);
        }
        String normalized = countryCode.strip().toUpperCase(Locale.ROOT);
        if (!ALL.equals(normalized) && !COUNTRIES.contains(normalized)) {
            throw new InvalidInputException("countryCode: 지원하지 않는 나라입니다.");
        }
        return normalized;
    }

    private Set<Long> followedArtists(Long memberId, RankingSnapshots.Selection<Artist> selection) {
        List<Long> ids = selection.rankings().stream().map(row -> row.score().targetId()).toList();
        return memberId == null || ids.isEmpty() ? Set.of() : follows.findAllByMemberIdAndArtistIdIn(memberId, ids).stream()
                .map(ArtistFollow::getArtistId).collect(Collectors.toSet());
    }
}
