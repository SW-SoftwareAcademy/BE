package com.jogakbo.domain.web3.exception;

import com.jogakbo.global.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter @RequiredArgsConstructor
public enum Web3ErrorCode implements BaseErrorCode {
    INVALID(HttpStatus.BAD_REQUEST, "WEB3_400_01", "Web3 요청 값을 확인해 주세요."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "WEB3_401_01", "조각보 로그인이 필요합니다."),
    CIRCLE_TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "WEB3_401_02", "지갑 로그인이 만료됐어요."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "WEB3_403_01", "내 주문이나 지갑이 아니에요."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "WEB3_404_01", "Web3 주문 정보를 찾을 수 없습니다."),
    CONFLICT(HttpStatus.CONFLICT, "WEB3_409_01", "현재 주문 상태에서 처리할 수 없습니다."),
    DUPLICATE(HttpStatus.CONFLICT, "WEB3_409_02", "같은 요청을 처리하고 있어요."),
    INSUFFICIENT_BALANCE(HttpStatus.UNPROCESSABLE_ENTITY, "WEB3_422_01", "USDC 잔액이 부족해요."),
    CIRCLE_ERROR(HttpStatus.BAD_GATEWAY, "WEB3_502_01", "지갑 서비스에 연결하지 못했어요."),
    UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "WEB3_503_01", "체인 주문을 확인하지 못했습니다. 잠시 후 다시 시도해 주세요.");
    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
