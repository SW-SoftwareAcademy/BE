package com.jogakbo.domain.settlement.exception;
import com.jogakbo.global.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
@Getter @RequiredArgsConstructor
public enum SettlementErrorCode implements BaseErrorCode {
    NOT_FOUND(HttpStatus.NOT_FOUND,"PAYMENT404_50","대상을 찾을 수 없습니다."),
    CONFLICT(HttpStatus.CONFLICT,"PAYMENT409_50","상태 또는 버전이 바뀌었거나 현재 처리할 수 없습니다."),
    ACCOUNT_CONFLICT(HttpStatus.CONFLICT,"ARTIST409_50","계좌 버전이 바뀌었습니다."),
    ACCOUNT_REQUEST_COOLDOWN(HttpStatus.TOO_MANY_REQUESTS,"SETTLEMENT429_01","계좌 등록 요청은24시간 후 다시 보낼 수 있습니다."),
    ENCRYPTION_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE,"ARTIST503_50","정산 계좌 암호화 설정을 확인해 주세요.");
    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
