package com.jogakbo.domain.participation.service;

import com.jogakbo.domain.participation.entity.Participation;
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

    // Invoked under the caller's project lock.
    void open(Participation ticket, ProjectCountry country, LocalDateTime deadline) {
        if (country == null || country.getSortedShippingTiers().isEmpty()) {
            throw new IllegalStateException("결제에 필요한 배송 설정이 없습니다. participationId=" + ticket.getId());
        }
        var estimate = BoardingPricing.calculate(ticket.getProject(), country, ticket.getQuantity(), country.getQuantity()).estimate();
        if (estimate.dutiesAndTaxes() == null) {
            throw new IllegalStateException("결제에 필요한 관부가세율이 없습니다. participationId=" + ticket.getId());
        }
        payments.save(ParticipationPayment.waiting(ticket, estimate, deadline));
    }
}
