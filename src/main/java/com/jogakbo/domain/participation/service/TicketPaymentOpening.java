package com.jogakbo.domain.participation.service;

import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.service.NotificationPublisher;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.repository.ParticipationPaymentRepository;
import com.jogakbo.domain.project.entity.ProjectCountry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
class TicketPaymentOpening {
    private final ParticipationPaymentRepository payments;
    private final NotificationPublisher notifications;
    private final com.jogakbo.domain.web3.service.EscrowOrderRegistry escrowOrders;

    // Invoked under the caller's project lock.
    void open(Participation ticket, ProjectCountry country, LocalDateTime deadline) {
        if (country == null || country.getSortedShippingTiers().isEmpty()) {
            throw new IllegalStateException("결제에 필요한 배송 설정이 없습니다. participationId=" + ticket.getId());
        }
        var estimate = BoardingPricing.calculate(ticket.getProject(), country, ticket.getQuantity(), country.getQuantity()).estimate();
        if (estimate.dutiesAndTaxes() == null) {
            throw new IllegalStateException("결제에 필요한 관부가세율이 없습니다. participationId=" + ticket.getId());
        }
        var payment = payments.save(ParticipationPayment.waiting(ticket, estimate, deadline));
        escrowOrders.open(ticket, payment);
        notifications.publish(ticket.getMemberId(), new NotificationPublisher.Notice(
                Notification.Type.PAYMENT_REQUEST, Notification.TargetType.PARTICIPATION, ticket.getId(),
                NotificationPublisher.PushPreference.PAYMENT, null), language -> switch (language) {
                    case "en" -> new NotificationPublisher.Text("Payment is open",
                            "Check your ticket for " + ticket.getProject().getTitle() + " and pay before its deadline.");
                    case "ja" -> new NotificationPublisher.Text("お支払いが開始されました",
                            ticket.getProject().getTitle() + "のチケットを確認し、期限までにお支払いください。");
                    case "fil" -> new NotificationPublisher.Text("Bukas na ang pagbabayad",
                            "Tingnan ang tiket para sa " + ticket.getProject().getTitle() + " at magbayad bago ang takdang oras.");
                    default -> new NotificationPublisher.Text("결제가 열렸어요",
                            ticket.getProject().getTitle() + "의 뱃표를 확인하고 결제 기한 안에 결제해 주세요.");
                });
    }
}
