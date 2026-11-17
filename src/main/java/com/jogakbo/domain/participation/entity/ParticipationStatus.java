package com.jogakbo.domain.participation.entity;

import java.util.Set;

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
