package com.jogakbo.domain.artist.dto.request;

import com.jogakbo.domain.artist.exception.ArtistErrorCode;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;

import java.util.Arrays;
import java.util.List;

public record ArtistSearchRequest(String keyword, List<Genre> genres, Sort sort, int page, int size) {
    public static ArtistSearchRequest parse(String keyword, String genres, String activityStatuses,
                                           String goodsTypes, String sort, String page, String size) {
        List<Genre> selectedGenres = parseValues("genres", genres, Genre.class);
        List<ActivityStatus> selectedActivities = parseValues("activityStatuses", activityStatuses, ActivityStatus.class);
        List<GoodsType> selectedGoodsTypes = parseValues("goodsTypes", goodsTypes, GoodsType.class);
        Sort selectedSort = parseValue("sort", sort, Sort.class);
        int pageNumber = parseNumber("page", page, 0, Integer.MAX_VALUE);
        int pageSize = parseNumber("size", size, 1, 100);
        if ((long) pageNumber * pageSize > Integer.MAX_VALUE) {
            throw new InvalidInputException("page: 조회할 수 있는 범위를 벗어났습니다.");
        }
        if (!selectedActivities.isEmpty() || !selectedGoodsTypes.isEmpty() || selectedSort == Sort.ACTIVE_PROJECTS) {
            throw new CustomException(ArtistErrorCode.SEARCH_OPTION_UNAVAILABLE);
        }
        return new ArtistSearchRequest(keyword == null ? "" : keyword.strip(), selectedGenres, selectedSort,
                pageNumber, pageSize);
    }

    private static <E extends Enum<E>> List<E> parseValues(String field, String value, Class<E> type) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split(",", -1))
                .map(token -> parseValue(field, token.strip(), type))
                .distinct()
                .toList();
    }

    private static <E extends Enum<E>> E parseValue(String field, String value, Class<E> type) {
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException exception) {
            throw new InvalidInputException(field + ": 허용되지 않는 값입니다.");
        }
    }

    private static int parseNumber(String field, String value, int minimum, int maximum) {
        try {
            int number = Integer.parseInt(value);
            if (number >= minimum && number <= maximum) {
                return number;
            }
        } catch (NumberFormatException ignored) {
            // 숫자가 아닌 값도 범위와 같은 입력 오류로 처리합니다.
        }
        throw new InvalidInputException(field + ": " + minimum + " 이상 " + maximum + " 이하로 입력해 주세요.");
    }

    public enum Genre { ILLUSTRATION, WEBTOON, CHARACTER, KOREAN_TRADITIONAL, KPOP }

    public enum Sort { RECOMMENDED, FOLLOWERS, NEWEST, ACTIVE_PROJECTS }

    private enum ActivityStatus { HAS_ACTIVE_PROJECT, DEPARTING_SOON, NEW_ARTIST }

    private enum GoodsType { KEYRING, STICKER, POSTCARD, ACRYLIC_STAND, OTHER }
}
