package com.jogakbo.domain.participation.service;

import com.jogakbo.domain.participation.dto.response.CardCheckout;
import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.entity.PaymentMethodType;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;

import java.time.LocalDateTime;

public final class CardCheckoutPolicy {
    private CardCheckoutPolicy() {}

    public static LocalDateTime deadline(Project project, ParticipationPayment payment) {
        var overall = project.getPaymentDeadline();
        var personal = payment.getPaymentDeadline();
        return overall != null && overall.isBefore(personal) ? overall : personal;
    }

    public static boolean payable(Participation ticket, Project project) {
        return ticket.getStatus() == ParticipationStatus.PAYMENT_PENDING && project.getStatus() == ProjectStatus.PAYMENT
                && project.getPaymentCompletedAt() == null;
    }

    public static CardCheckout.State state(Participation ticket, ParticipationPayment payment, LocalDateTime now) {
        if (payment.getPaymentMethodType() != PaymentMethodType.CARD) return null;
        if (payment.getStatus() == ParticipationPayment.Status.REFUNDED) return CardCheckout.State.REFUNDED;
        if (payment.hasBeenPaid()) return CardCheckout.State.PAID;
        if (ParticipationPayment.CARD_APPROVAL_CANCELLED.equals(payment.getLastFailureCode())) return CardCheckout.State.CANCELLED;
        if (ParticipationPayment.CARD_APPROVAL_REVIEW.equals(payment.getLastFailureCode())
                || ParticipationPayment.CARD_CANCELLATION_PENDING.equals(payment.getLastFailureCode())) {
            return CardCheckout.State.REVIEW_REQUIRED;
        }
        if (payment.getStatus() == ParticipationPayment.Status.EXPIRED || !payable(ticket, ticket.getProject())
                || !now.isBefore(deadline(ticket.getProject(), payment))) return CardCheckout.State.EXPIRED;
        return payment.getStatus() == ParticipationPayment.Status.FAILED ? CardCheckout.State.FAILED : CardCheckout.State.WAITING;
    }

    public static boolean canPay(Participation ticket, ParticipationPayment payment, LocalDateTime now) {
        var state = state(ticket, payment, now);
        return (state == CardCheckout.State.WAITING || state == CardCheckout.State.FAILED)
                && (payment.getPgPaymentId() == null || payment.getPgPaymentId().startsWith("jogakbocard"));
    }
}
