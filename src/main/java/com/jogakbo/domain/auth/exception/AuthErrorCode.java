package com.jogakbo.domain.auth.exception;

import com.jogakbo.global.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum AuthErrorCode implements BaseErrorCode {

    PASSWORD_REUSED(HttpStatus.BAD_REQUEST, "AUTH400_09", "이전 비밀번호와 다른 비밀번호를 입력해 주세요."),

    EMAIL_VERIFICATION_RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "AUTH429_02", "잠시 후 인증 이메일을 다시 요청해 주세요."),

    INVALID_RESET_TOKEN(HttpStatus.BAD_REQUEST, "AUTH400_05", "재설정 링크가 유효하지 않습니다."),
    EXPIRED_RESET_TOKEN(HttpStatus.BAD_REQUEST, "AUTH400_06", "재설정 링크가 만료되었습니다."),
    EMAIL_NOT_FOUND(HttpStatus.NOT_FOUND, "AUTH404_01", "가입되지 않은 이메일입니다."),
    GOOGLE_ONLY_ACCOUNT(HttpStatus.CONFLICT, "AUTH409_06", "Google로 가입한 계정입니다. Google로 계속해 주세요."),
    PASSWORD_RESET_RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "AUTH429_03", "잠시 후 재설정 메일을 다시 요청해 주세요."),
    PASSWORD_RESET_SEND_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "AUTH500_03", "비밀번호 재설정 이메일 발송에 실패했습니다."),

    INVALID_SIGNUP_TOKEN(HttpStatus.UNAUTHORIZED, "AUTH401_06", "가입 임시 토큰이 유효하지 않거나 만료되었습니다."),

    INVALID_EMAIL_PROOF(HttpStatus.BAD_REQUEST, "AUTH400_08", "이메일 인증을 다시 진행해 주세요."),
    ARTIST_NAME_ALREADY_EXISTS(HttpStatus.CONFLICT, "AUTH409_04", "이미 사용 중인 활동명입니다."),
    REJOIN_RESTRICTED(HttpStatus.CONFLICT, "AUTH409_07", "탈퇴 후 재가입 제한 기간입니다."),

    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "AUTH401_03", "이메일 또는 비밀번호가 맞지 않습니다."),
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "AUTH401_04", "리프레시 토큰이 유효하지 않거나 만료되었습니다."),
    REUSED_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "AUTH401_05", "이미 사용된 리프레시 토큰입니다. 다시 로그인해 주세요."),
    ACCOUNT_UNAVAILABLE(HttpStatus.FORBIDDEN, "AUTH403_01", "현재 이용할 수 없는 계정입니다."),
    ADMIN_ACCESS_REQUIRED(HttpStatus.FORBIDDEN, "AUTH403_02", "관리자 권한이 없는 계정입니다."),
    LOGIN_LOCKED(HttpStatus.TOO_MANY_REQUESTS, "AUTH429_01", "로그인을 잠시 멈췄습니다. 잠시 후 다시 시도해 주세요."),

    PASSWORD_MISMATCH(HttpStatus.BAD_REQUEST, "AUTH400_01", "비밀번호와 비밀번호 확인이 일치하지 않습니다."),
    INVALID_VERIFICATION_CODE(HttpStatus.BAD_REQUEST, "AUTH400_03", "인증번호가 올바르지 않습니다."),
    EXPIRED_VERIFICATION_CODE(HttpStatus.BAD_REQUEST, "AUTH400_04", "인증번호가 만료되었습니다."),
    VERIFICATION_ATTEMPTS_EXHAUSTED(HttpStatus.BAD_REQUEST, "AUTH400_10", "인증번호를 5회 틀렸습니다. 인증번호를 다시 요청해 주세요."),
    INVALID_GOOGLE_TOKEN(HttpStatus.UNAUTHORIZED, "AUTH401_01", "유효하지 않은 Google ID 토큰입니다."),
    GOOGLE_EMAIL_NOT_VERIFIED(HttpStatus.UNAUTHORIZED, "AUTH401_02", "Google에서 인증되지 않은 이메일입니다."),
    EMAIL_ALREADY_EXISTS(HttpStatus.CONFLICT, "AUTH409_01", "이미 가입된 이메일입니다."),
    NICKNAME_ALREADY_EXISTS(HttpStatus.CONFLICT, "AUTH409_02", "이미 사용 중인 닉네임입니다."),
    GOOGLE_ACCOUNT_LINK_REQUIRED(HttpStatus.CONFLICT, "AUTH409_03", "이미 이메일로 가입된 계정입니다. 이메일로 로그인해 주세요."),
    GOOGLE_LOGIN_NOT_CONFIGURED(HttpStatus.INTERNAL_SERVER_ERROR, "AUTH500_02", "Google 로그인이 설정되지 않았습니다."),
    EMAIL_SEND_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "AUTH500_01", "인증 이메일 발송에 실패했습니다.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
