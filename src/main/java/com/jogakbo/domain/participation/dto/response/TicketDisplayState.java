package com.jogakbo.domain.participation.dto.response;

import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationPayment;

public enum TicketDisplayState {
    BOARDING, WAITING, PAYMENT_PENDING, DEPARTURE_PENDING, DEPARTED, RECEIVED,
    RECRUIT_FAILED, PAYMENT_EXPIRED, CANCELLED, WAITING_ENDED;

    public static TicketDisplayState from(Participation ticket, ParticipationPayment payment) {
        return switch (ticket.displaySourceStatus()) {
            case BOARDING -> BOARDING;
            case WAITING -> WAITING;
            case PAYMENT_PENDING -> PAYMENT_PENDING;
            case DEPARTURE_PENDING, PRODUCTION -> ticket.getProject().getProductionCompletedAt() != null
                    && payment != null && payment.getStatus() == ParticipationPayment.Status.PAID
                    ? DEPARTED : DEPARTURE_PENDING;
            case SHIPPED -> DEPARTED;
            case RECEIVED -> RECEIVED;
            case RECRUIT_FAILED -> RECRUIT_FAILED;
            case EXPIRED -> PAYMENT_EXPIRED;
            case CANCELLED -> CANCELLED;
            case WAITING_ENDED -> WAITING_ENDED;
        };
    }
}
