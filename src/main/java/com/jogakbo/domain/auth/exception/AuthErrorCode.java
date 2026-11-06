package com.jogakbo.domain.auth.exception;

import com.jogakbo.global.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum AuthErrorCode implements BaseErrorCode {

    PASSWORD_MISMATCH(HttpStatus.BAD_REQUEST, "AUTH400_01", "비밀번호와 비밀번호 확인이 일치하지 않습니다."),
    EMAIL_VERIFICATION_REQUIRED(HttpStatus.BAD_REQUEST, "AUTH400_02", "이메일 인증이 필요합니다."),
    INVALID_VERIFICATION_CODE(HttpStatus.BAD_REQUEST, "AUTH400_03", "인증번호가 올바르지 않습니다."),
    EXPIRED_VERIFICATION_CODE(HttpStatus.BAD_REQUEST, "AUTH400_04", "인증번호가 만료되었습니다."),
    INVALID_GOOGLE_TOKEN(HttpStatus.UNAUTHORIZED, "AUTH401_01", "유효하지 않은 Google ID 토큰입니다."),
    GOOGLE_EMAIL_NOT_VERIFIED(HttpStatus.UNAUTHORIZED, "AUTH401_02", "Google에서 인증되지 않은 이메일입니다."),
    EMAIL_ALREADY_EXISTS(HttpStatus.CONFLICT, "AUTH409_01", "이미 가입된 이메일입니다."),
    NICKNAME_ALREADY_EXISTS(HttpStatus.CONFLICT, "AUTH409_02", "이미 사용 중인 닉네임입니다."),
    GOOGLE_ACCOUNT_LINK_REQUIRED(HttpStatus.CONFLICT, "AUTH409_03", "동일한 이메일의 기존 계정이 있습니다. 계정 연결이 필요합니다."),
    GOOGLE_LOGIN_NOT_CONFIGURED(HttpStatus.INTERNAL_SERVER_ERROR, "AUTH500_02", "Google 로그인이 설정되지 않았습니다."),
    EMAIL_SEND_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "AUTH500_01", "인증 이메일 발송에 실패했습니다.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
