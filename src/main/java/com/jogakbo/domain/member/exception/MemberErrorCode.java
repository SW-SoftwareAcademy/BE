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
    COUNTRY_CHANGE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "MEMBER503_01", "현재 위치 변경을 아직 사용할 수 없습니다.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
