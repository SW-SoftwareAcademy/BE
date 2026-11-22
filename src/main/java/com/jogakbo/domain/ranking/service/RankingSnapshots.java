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
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
class RankingSnapshots {
    static final String ALL = "ALL";
    private static final int VISIBILITY_BATCH_SIZE = 100;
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
                .toList()));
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
        <T> Selection<T> select(String requested, int size, Function<List<Long>, List<T>> loadVisible,
                                Function<T, Long> targetId) {
            int countryLimit = ALL.equals(requested) ? size : Math.max(size, MIN_COUNTRY_RANKINGS);
            var countryRows = visibleRows(requested, countryLimit, loadVisible, targetId);
            String applied = !ALL.equals(requested) && countryRows.size() < MIN_COUNTRY_RANKINGS ? ALL : requested;
            var selected = applied.equals(requested) ? countryRows : visibleRows(applied, size, loadVisible, targetId);
            var responseRows = selected.subList(0, Math.min(size, selected.size()));
            var selectedIds = responseRows.stream().map(entry -> entry.score().targetId()).collect(Collectors.toSet());
            Map<Long, Integer> previousRanks = new HashMap<>();
            List<Score> previousRows = rows(previous, applied);
            for (int index = 0; index < previousRows.size() && previousRanks.size() < selectedIds.size(); index++) {
                long id = previousRows.get(index).targetId();
                if (selectedIds.contains(id)) {
                    previousRanks.put(id, index + 1);
                }
            }
            List<RankedScore<T>> ranked = new ArrayList<>();
            for (int index = 0; index < responseRows.size(); index++) {
                VisibleScore<T> entry = responseRows.get(index);
                int rank = index + 1;
                ranked.add(new RankedScore<>(rank, previousRanks.get(entry.score().targetId()), entry.score(), entry.target()));
            }
            return new Selection<>(applied, ranked);
        }

        private <T> List<VisibleScore<T>> visibleRows(String country, int limit, Function<List<Long>, List<T>> loadVisible,
                                                       Function<T, Long> targetId) {
            List<Score> candidates = rows(current, country);
            List<VisibleScore<T>> result = new ArrayList<>();
            for (int start = 0; start < candidates.size() && result.size() < limit; start += VISIBILITY_BATCH_SIZE) {
                List<Score> batch = candidates.subList(start, Math.min(start + VISIBILITY_BATCH_SIZE, candidates.size()));
                var visible = loadVisible.apply(batch.stream().map(Score::targetId).toList()).stream()
                        .collect(Collectors.toMap(targetId, Function.identity()));
                batch.stream().filter(score -> visible.containsKey(score.targetId())).limit(limit - result.size())
                        .map(score -> new VisibleScore<>(score, visible.get(score.targetId()))).forEach(result::add);
            }
            return result;
        }

        private static List<Score> rows(Map<String, List<Score>> rankings, String country) {
            return rankings.getOrDefault(country, List.of());
        }
    }

    private record VisibleScore<T>(Score score, T target) {}

    record Selection<T>(String country, List<RankedScore<T>> rankings) {}

    record RankedScore<T>(int rank, Integer previousRank, Score score, T target) {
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
