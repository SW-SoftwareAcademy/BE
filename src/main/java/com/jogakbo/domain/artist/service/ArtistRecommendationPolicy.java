package com.jogakbo.domain.artist.service;

import com.jogakbo.domain.artist.dto.request.ArtistSearchRequest.Genre;
import java.time.LocalDate;
import java.util.*;

/** ARTIST-RECOMMENDATION-20261126의 초기 가중치와 순수 계산. */
public final class ArtistRecommendationPolicy {
    private ArtistRecommendationPolicy() {}
    public static final int ACTIVE = 15, SOON = 10, RECENT_POST = 10, POPULARITY = 10;
    public static final int TASTE = 25, COUNTRY_ACTIVE = 10, COUNTRY_PARTICIPANTS = 5;
    public static final int NEW_ARTIST = 10, DAILY = 5, FOLLOW_PENALTY = 30;
    public static final int BOARDING_WEIGHT = 3, FOLLOW_WEIGHT = 2, LIKE_WEIGHT = 1, SURVEY_WEIGHT = 1;
    public static final int ARTIST_CAP = 5, RECENT_DAYS = 7, NEW_DAYS = 30, SOON_DAYS = 3, COUNTRY_TARGET = 10;
    public static final double SMOOTHING = 3, PRIOR = 0.2;
    public static final long SHUFFLE_MODULUS = 1_000_003, SHUFFLE_MULTIPLIER = 48_271;

    public record History(long artistId, String genres, long weight) {}

    public static Map<Genre, Double> taste(List<History> history) {
        Map<Long, Long> weights = new HashMap<>();
        Map<Long, String> genres = new HashMap<>();
        for (History row : history) {
            weights.merge(row.artistId(), row.weight(), Long::sum);
            genres.put(row.artistId(), row.genres());
        }
        EnumMap<Genre, Double> totals = new EnumMap<>(Genre.class);
        for (var entry : weights.entrySet()) {
            String value = genres.get(entry.getKey());
            if (value == null || value.isBlank()) continue;
            List<Genre> selected = Arrays.stream(value.split(",")).map(Genre::valueOf).distinct().toList();
            double share = (double) Math.min(ARTIST_CAP, entry.getValue()) / selected.size();
            selected.forEach(g -> totals.merge(g, share, Double::sum));
        }
        double sum = totals.values().stream().mapToDouble(Double::doubleValue).sum();
        EnumMap<Genre, Double> result = new EnumMap<>(Genre.class);
        if (sum == 0) return result;
        for (Genre genre : Genre.values()) {
            result.put(genre, (totals.getOrDefault(genre, 0.0) + SMOOTHING * PRIOR) / (sum + SMOOTHING));
        }
        return Collections.unmodifiableMap(result);
    }

    // SHA-256으로 날짜·주체를 섞고 작은 정수만 SQL에 전달합니다. DB에서는 정수 mod만 사용합니다.
    public static long dailySeed(Long memberId, LocalDate kstDate) {
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256").digest(
                    ((memberId == null ? 0 : memberId) + ":" + kstDate.format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE))
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return Math.floorMod(java.nio.ByteBuffer.wrap(hash).getLong(), SHUFFLE_MODULUS);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static double dailyScore(long artistId, long seed) {
        long residue = Math.floorMod(artistId, SHUFFLE_MODULUS);
        return DAILY * (double) ((residue * SHUFFLE_MULTIPLIER + seed) % SHUFFLE_MODULUS)
                / (SHUFFLE_MODULUS - 1);
    }
}
