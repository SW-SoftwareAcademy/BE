package com.jogakbo.domain.artist.dto.request;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.jogakbo.domain.artist.exception.ArtistErrorCode;
import com.jogakbo.global.common.PageQuery;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import org.springframework.data.domain.PageRequest;

import java.util.Arrays;
import java.util.List;

public record ArtistSearchRequest(String keyword, List<Genre> genres, Sort sort, int page, int size) {
    public static ArtistSearchRequest parse(String keyword, String genres, String activityStatuses,
                                           String goodsTypes, String sort, String page, String size) {
        List<Genre> selectedGenres = parseValues("genres", genres, Genre.class);
        List<ActivityStatus> selectedActivities = parseValues("activityStatuses", activityStatuses, ActivityStatus.class);
        List<GoodsType> selectedGoodsTypes = parseValues("goodsTypes", goodsTypes, GoodsType.class);
        Sort selectedSort = parseValue("sort", sort, Sort.class);
        PageRequest pageable = PageQuery.parse(page, size);
        if (!selectedActivities.isEmpty() || !selectedGoodsTypes.isEmpty() || selectedSort == Sort.ACTIVE_PROJECTS) {
            throw new CustomException(ArtistErrorCode.SEARCH_OPTION_UNAVAILABLE);
        }
        return new ArtistSearchRequest(keyword == null ? "" : keyword.strip(), selectedGenres, selectedSort,
                pageable.getPageNumber(), pageable.getPageSize());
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

    public enum Genre { ILLUSTRATION, WEBTOON, CHARACTER, @JsonAlias("K_TRADITIONAL") KOREAN_TRADITIONAL, KPOP }

    public enum Sort { RECOMMENDED, FOLLOWERS, NEWEST, ACTIVE_PROJECTS }

    private enum ActivityStatus { HAS_ACTIVE_PROJECT, DEPARTING_SOON, NEW_ARTIST }

    private enum GoodsType { KEYRING, STICKER, POSTCARD, ACRYLIC_STAND, OTHER }
}
