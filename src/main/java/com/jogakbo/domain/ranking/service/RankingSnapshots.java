package com.jogakbo.domain.ranking.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.ranking.dto.response.RankingResponses;
import com.jogakbo.domain.ranking.entity.RankingMode;
import com.jogakbo.domain.ranking.entity.RankingSnapshot;
import com.jogakbo.domain.ranking.repository.RankingReadRepository;
import com.jogakbo.domain.ranking.repository.RankingSnapshotRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Component
@RequiredArgsConstructor
class RankingSnapshots {
    static final String ALL = "ALL";
    private static final int MAX_RANKINGS = 100;
    private static final int MIN_COUNTRY_RANKINGS = 3;
    private static final TypeReference<Map<String, List<Score>>> SCORE_MAP = new TypeReference<>() {};
    private final RankingSnapshotRepository snapshots;
    private final ObjectMapper json;

    Snapshot current(RankingMode mode, RankingWindow window, Supplier<List<RankingReadRepository.ScoreRow>> rows) {
        RankingSnapshot snapshot = snapshots.findById(mode).orElse(null);
        if (snapshot == null || snapshot.getWindowKey() < window.key()) {
            snapshots.storeIfNewer(mode.name(), window.key(), encode(ranks(rows.get())));
            snapshot = snapshots.findById(mode).orElseThrow();
        }
        return new Snapshot(decode(snapshot.getCurrentRankings()), decode(snapshot.getPreviousRankings()));
    }

    private static Map<String, List<Score>> ranks(List<RankingReadRepository.ScoreRow> rows) {
        Map<String, Map<Long, Long>> totals = new HashMap<>();
        for (var row : rows) {
            totals.computeIfAbsent(ALL, key -> new HashMap<>()).merge(row.getTargetId(), row.getMetricValue(), Long::sum);
            String country = row.getCountryCode();
            if (country != null && !ALL.equals(country)) {
                totals.computeIfAbsent(country, key -> new HashMap<>()).merge(row.getTargetId(), row.getMetricValue(), Long::sum);
            }
        }
        return totals.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, group -> group.getValue().entrySet().stream()
                .map(entry -> new Score(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparingLong(Score::value).reversed().thenComparingLong(Score::targetId))
                .limit(MAX_RANKINGS).toList()));
    }

    private String encode(Map<String, List<Score>> scores) {
        try {
            return json.writeValueAsString(scores);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("랭킹 스냅샷을 저장할 수 없습니다.", exception);
        }
    }

    private Map<String, List<Score>> decode(String payload) {
        if (payload == null) {
            return Map.of();
        }
        try {
            return json.readValue(payload, SCORE_MAP);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("랭킹 스냅샷을 읽을 수 없습니다.", exception);
        }
    }

    record Score(long targetId, long value) {}

    record Snapshot(Map<String, List<Score>> current, Map<String, List<Score>> previous) {
        Set<Long> candidateIds(String country) {
            return Stream.of(country, ALL).distinct().flatMap(code -> rows(current, code).stream())
                    .map(Score::targetId).collect(Collectors.toSet());
        }

        Selection select(String requested, int size, Predicate<Long> visible) {
            List<Score> countryRows = visibleRows(requested, visible);
            String applied = !ALL.equals(requested) && countryRows.size() < MIN_COUNTRY_RANKINGS ? ALL : requested;
            List<Score> selected = applied.equals(requested) ? countryRows : visibleRows(applied, visible);
            Map<Long, Integer> previousRanks = new HashMap<>();
            List<Score> previousRows = rows(previous, applied);
            for (int index = 0; index < previousRows.size(); index++) {
                previousRanks.put(previousRows.get(index).targetId(), index + 1);
            }
            List<RankedScore> ranked = new ArrayList<>();
            for (int index = 0; index < Math.min(size, selected.size()); index++) {
                Score entry = selected.get(index);
                int rank = index + 1;
                ranked.add(new RankedScore(rank, previousRanks.get(entry.targetId()), entry));
            }
            return new Selection(applied, ranked);
        }

        private List<Score> visibleRows(String country, Predicate<Long> visible) {
            return rows(current, country).stream().filter(score -> visible.test(score.targetId())).toList();
        }

        private static List<Score> rows(Map<String, List<Score>> rankings, String country) {
            return rankings.getOrDefault(country, List.of());
        }
    }

    record Selection(String country, List<RankedScore> rankings) {}

    record RankedScore(int rank, Integer previousRank, Score score) {
        RankingResponses.Change changeType() {
            if (previousRank == null) {
                return RankingResponses.Change.NEW;
            }
            return previousRank > rank ? RankingResponses.Change.UP
                    : previousRank < rank ? RankingResponses.Change.DOWN : RankingResponses.Change.SAME;
        }

        Integer changeValue() {
            return previousRank == null || previousRank == rank ? null : Math.abs(previousRank - rank);
        }
    }
}
