package com.jogakbo.domain.participation.dto.response;

import com.jogakbo.global.common.PriceDisplay;

import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.global.common.PageInfo;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public record TicketList(Map<String, Long> counts, PendingPayment pendingPayment, List<Item> content, PageInfo pageInfo) {
    public record PendingPayment(long count, LocalDateTime nearestDeadline, Long participationId) {}
    public record ProjectSummary(Long projectId, String title, String thumbnailUrl, String artistName,
                                 @io.swagger.v3.oas.annotations.media.Schema(description = "TAKEN_DOWN은 결제·신규 탑승 불가이며 뱃표 원상태는 보존합니다.")
                                 com.jogakbo.domain.project.entity.ProjectStatus status) {}
    public record Item(Long participationId, ParticipationStatus status, Integer boardingNumber, Integer waitingNumber,
                       ProjectSummary project, String countryCode, int quantity, Integer paymentAmount,
                       LocalDateTime paymentDeadline, Integer currentQuantity, Integer goalQuantity,
                       LocalDateTime recruitDeadline, Long paidCount, Long participantCount, String progressNote,
                       LocalDateTime finishedAt, Integer refundAmount, TicketDisplayState displayState,
                       PriceDisplay displayPaymentAmount, PriceDisplay displayRefundAmount) {}
}
