package com.jogakbo.domain.member.exception;

import com.jogakbo.global.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum MemberErrorCode implements BaseErrorCode {
    NICKNAME_ALREADY_EXISTS(HttpStatus.CONFLICT, "MEMBER409_01", "이미 사용 중인 닉네임입니다."),
    ADDRESS_NOT_FOUND(HttpStatus.NOT_FOUND, "MEMBER404_01", "배송지를 찾을 수 없습니다."),
    COUNTRY_CHANGE_UNAVAILABLE(HttpStatus.CONFLICT, "MEMBER409_02", "탑승 중인 뱃표가 있어 현재 위치를 바꿀 수 없습니다."),
    WITHDRAWAL_BLOCKED_BY_TICKETS(HttpStatus.CONFLICT, "MEMBER409_03", "진행 중인 뱃표가 있어 탈퇴할 수 없습니다."),
    WITHDRAWAL_BLOCKED_BY_BALANCE(HttpStatus.CONFLICT, "MEMBER409_04", "지갑에 USDC 잔액이 있어 탈퇴할 수 없습니다."),
    MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "MEMBER404_50", "대상을 찾을 수 없습니다."),
    MEMBER_CONFLICT(HttpStatus.CONFLICT, "MEMBER409_50", "상태·버전이 바뀌었거나 현재 처리할 수 없습니다.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
