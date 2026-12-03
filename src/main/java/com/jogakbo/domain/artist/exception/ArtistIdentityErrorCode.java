package com.jogakbo.domain.artist.exception;

import com.jogakbo.global.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ArtistIdentityErrorCode implements BaseErrorCode {
    NOT_FOUND(HttpStatus.NOT_FOUND, "ARTIST404_60", "본인확인 요청을 찾을 수 없습니다."),
    NOT_COMPLETED(HttpStatus.CONFLICT, "ARTIST409_60", "본인확인이 아직 완료되지 않았습니다."),
    FAILED(HttpStatus.CONFLICT, "ARTIST409_61", "본인확인에 실패했거나 요청이 만료됐습니다. 다시 시작해 주세요."),
    REJECTED(HttpStatus.CONFLICT, "ARTIST409_62", "인정할 수 없는 본인확인 결과입니다."),
    UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "ARTIST503_60", "본인확인 서비스를 사용할 수 없습니다.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
