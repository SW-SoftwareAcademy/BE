package com.jogakbo.domain.artist.exception;

import com.jogakbo.global.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ArtistApplicationErrorCode implements BaseErrorCode {
    PORTFOLIO_REQUIRED(HttpStatus.BAD_REQUEST, "APPLICATION400_01",
            "대표 SNS, 포트폴리오 사이트, 포트폴리오 파일 중 하나 이상을 입력해야 합니다."),
    APPLICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "APPLICATION404_01", "작가 신청 내역을 찾을 수 없습니다."),
    REVIEW_TARGET_NOT_FOUND(HttpStatus.NOT_FOUND, "APPLICATION404_50", "대상을 찾을 수 없습니다."),
    APPLICATION_ALREADY_PENDING(HttpStatus.CONFLICT, "APPLICATION409_01", "이미 심사 중인 작가 신청이 있습니다."),
    ARTIST_ALREADY_APPROVED(HttpStatus.CONFLICT, "APPLICATION409_02", "이미 작가로 승인된 계정입니다."),
    REVIEW_CONFLICT(HttpStatus.CONFLICT, "APPLICATION409_50", "상태 또는 버전이 바뀌었거나 현재 처리할 수 없습니다."),
    PROFILE_CONFLICT(HttpStatus.CONFLICT, "ARTIST409_50", "상태 또는 버전이 바뀌었거나 현재 처리할 수 없습니다."),
    APPROVED_ARTIST_REQUIRED(HttpStatus.FORBIDDEN, "ARTIST403_50", "승인된 작가 권한이 필요합니다.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
