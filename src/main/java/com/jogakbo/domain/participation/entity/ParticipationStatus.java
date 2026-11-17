package com.jogakbo.domain.participation.entity;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Set;

@Schema(description = """
        진행 중 뱃표
        - BOARDING 탑승 중, WAITING 자리 대기, PAYMENT_PENDING 결제 대기
        - DEPARTURE_PENDING 출항 대기, PRODUCTION 제작 중, SHIPPED 발송 완료

        지난 뱃표
        - RECEIVED 수령 완료, CANCELLED 취소, EXPIRED 결제 기한 만료
        - RECRUIT_FAILED 모집 실패, WAITING_ENDED 대기 종료
        """)
public enum ParticipationStatus {
    BOARDING, WAITING, PAYMENT_PENDING, DEPARTURE_PENDING, PRODUCTION, SHIPPED,
    RECEIVED, CANCELLED, EXPIRED, RECRUIT_FAILED, WAITING_ENDED;

    public static final Set<ParticipationStatus> ACTIVE =
            Set.of(BOARDING, WAITING, PAYMENT_PENDING, DEPARTURE_PENDING, PRODUCTION, SHIPPED);
    public static final Set<ParticipationStatus> CANCELLED_OR_FAILED =
            Set.of(CANCELLED, EXPIRED, RECRUIT_FAILED, WAITING_ENDED);
    public static final Set<ParticipationStatus> PAST =
            Set.of(RECEIVED, CANCELLED, EXPIRED, RECRUIT_FAILED, WAITING_ENDED);
}
