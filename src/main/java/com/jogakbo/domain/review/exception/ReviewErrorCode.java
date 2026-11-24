package com.jogakbo.domain.review.exception;

import com.jogakbo.global.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ReviewErrorCode implements BaseErrorCode {
    REVIEW_NOT_FOUND(HttpStatus.NOT_FOUND, "REVIEW404_01", "후기를 찾을 수 없습니다."),
    OWN_REVIEW(HttpStatus.CONFLICT, "REVIEW409_01", "자신의 후기에는 도움돼요를 누를 수 없습니다.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
