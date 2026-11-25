package com.jogakbo.domain.support.exception;
import com.jogakbo.global.exception.BaseErrorCode;
import lombok.*;
import org.springframework.http.HttpStatus;
@Getter @RequiredArgsConstructor
public enum SupportErrorCode implements BaseErrorCode {
    NOT_FOUND(HttpStatus.NOT_FOUND,"SUPPORT404_50","대상을 찾을 수 없습니다."),
    CONFLICT(HttpStatus.CONFLICT,"SUPPORT409_50","상태·버전이 바뀌었거나 같은 키로 다른 요청을 보냈습니다."),
    LIMIT(HttpStatus.CONFLICT,"SUPPORT409_51","답변을 기다리는 문의가 너무 많습니다.");
    private final HttpStatus httpStatus;private final String code;private final String message;
}
