package com.jogakbo.domain.artist.exception;

import com.jogakbo.global.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ArtistErrorCode implements BaseErrorCode {
    ARTIST_NOT_FOUND(HttpStatus.NOT_FOUND, "ARTIST404_01", "작가를 찾을 수 없습니다."),
    FOLLOW_REQUIRED(HttpStatus.CONFLICT, "ARTIST409_01", "팔로우한 작가만 알림을 설정할 수 있습니다."),
    SEARCH_OPTION_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "ARTIST503_01", "아직 사용할 수 없는 검색 조건입니다.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
