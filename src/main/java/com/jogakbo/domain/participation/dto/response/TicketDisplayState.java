package com.jogakbo.domain.participation.dto.response;

import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.ParticipationStatus;

import java.util.List;

public enum TicketDisplayState {
    BOARDING, WAITING, PAYMENT_PENDING, DEPARTURE_PENDING, DEPARTED, RECEIVED,
    RECRUIT_FAILED, PAYMENT_EXPIRED, CANCELLED, WAITING_ENDED;

    public static final List<TicketDisplayState> ACTIVE =
            List.of(BOARDING, WAITING, PAYMENT_PENDING, DEPARTURE_PENDING, DEPARTED);
    public static final List<TicketDisplayState> PAST =
            List.of(RECEIVED, RECRUIT_FAILED, PAYMENT_EXPIRED, CANCELLED, WAITING_ENDED);

    public static TicketDisplayState from(Participation ticket, ParticipationPayment payment) {
        boolean completed = ticket.getProject().getProductionCompletedAt() != null
                && payment != null && payment.getStatus() == ParticipationPayment.Status.PAID;
        return from(ticket.displaySourceStatus(), completed);
    }

    public static TicketDisplayState from(ParticipationStatus status, boolean departed) {
        return switch (status) {
            case BOARDING -> BOARDING;
            case WAITING -> WAITING;
            case PAYMENT_PENDING -> PAYMENT_PENDING;
            case DEPARTURE_PENDING, PRODUCTION -> departed ? DEPARTED : DEPARTURE_PENDING;
            case SHIPPED -> DEPARTED;
            case RECEIVED -> RECEIVED;
            case RECRUIT_FAILED -> RECRUIT_FAILED;
            case EXPIRED -> PAYMENT_EXPIRED;
            case CANCELLED -> CANCELLED;
            case WAITING_ENDED -> WAITING_ENDED;
        };
    }
}
