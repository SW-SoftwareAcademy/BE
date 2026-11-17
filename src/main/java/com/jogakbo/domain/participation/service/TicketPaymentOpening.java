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
            return;
        }
        var pricing = BoardingPricing.calculate(ticket.getProject(), country, ticket.getQuantity(), country.getQuantity());
        if (pricing.estimate().dutiesAndTaxes() != null) {
            payments.save(ParticipationPayment.waiting(ticket, pricing.estimate(), deadline));
        }
    }
}
