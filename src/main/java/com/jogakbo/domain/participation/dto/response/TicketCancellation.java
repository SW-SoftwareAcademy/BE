package com.jogakbo.domain.participation.dto.response;

import com.jogakbo.domain.participation.entity.ParticipationStatus;
import java.time.LocalDateTime;

public record TicketCancellation(Long participationId, ParticipationStatus status, LocalDateTime cancelledAt) {}
