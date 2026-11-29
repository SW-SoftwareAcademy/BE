package com.jogakbo.domain.web3.exception;

import com.jogakbo.global.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter @RequiredArgsConstructor
public enum Web3ErrorCode implements BaseErrorCode {
    INVALID(HttpStatus.BAD_REQUEST, "WEB3_400_01", "Web3 요청 값을 확인해 주세요."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "WEB3_401_01", "조각보 로그인이 필요합니다."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "WEB3_403_01", "본인 주문만 조회할 수 있습니다."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "WEB3_404_01", "Web3 주문 정보를 찾을 수 없습니다."),
    CONFLICT(HttpStatus.CONFLICT, "WEB3_409_01", "현재 주문 상태에서 처리할 수 없습니다."),
    UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "WEB3_503_01", "체인 주문을 확인하지 못했습니다. 잠시 후 다시 시도해 주세요.");
    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
