package com.jogakbo.domain.artist.dto.request;

import com.jogakbo.global.common.PageQuery;
import com.jogakbo.global.exception.InvalidInputException;
import org.springframework.data.domain.Pageable;

public record ArtistBoatRequest(Status status, Pageable pageable) {
    public enum Status { ALL, SURVEY, UPCOMING, SAILING, COMPLETED }

    public static ArtistBoatRequest parse(String status, String page, String size) {
        try {
            return new ArtistBoatRequest(status == null ? Status.ALL : Status.valueOf(status), PageQuery.parse(page, size));
        } catch (IllegalArgumentException exception) {
            throw new InvalidInputException("status: 허용되지 않는 값입니다.");
        }
    }
}
