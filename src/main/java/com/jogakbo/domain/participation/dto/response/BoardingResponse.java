package com.jogakbo.domain.participation.dto.response;

import com.jogakbo.domain.participation.entity.Participation.Type;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.global.common.PriceDisplay;

import java.time.LocalDateTime;

public record BoardingResponse(Long participationId, Type type, ParticipationStatus status, Integer boardingNumber,
                               Integer waitingNumber, Long projectId, String projectTitle, String artistName,
                               String countryCode, int quantity, LocalDateTime boardedAt, long estimatedAmount,
                               Integer quantityToNextShippingTier, PriceDisplay displayEstimatedAmount) {}
