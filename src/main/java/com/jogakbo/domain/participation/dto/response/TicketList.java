package com.jogakbo.domain.participation.dto.response;

import com.jogakbo.domain.translation.dto.TranslationView;

import com.jogakbo.global.common.PriceDisplay;

import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.global.common.PageInfo;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public record TicketList(Map<String, Long> counts, PendingPayment pendingPayment, List<Item> content, PageInfo pageInfo) {
    public record PendingPayment(long count, LocalDateTime nearestDeadline, Long participationId) {}
    @TranslationView(type="PROJECT",id="projectId",fields={"title"})
public record ProjectSummary(Long projectId, String title, String thumbnailUrl, String artistName,
                                 @io.swagger.v3.oas.annotations.media.Schema(description = "TAKEN_DOWN은 결제·신규 탑승 불가이며 뱃표 원상태는 보존합니다.")
                                 com.jogakbo.domain.project.entity.ProjectStatus status,
                                 @io.swagger.v3.oas.annotations.media.Schema(description = "공동제작 전체 목표 금액 대비 모인 금액 비율(%)", example = "104") long achievementRate,
                                 @io.swagger.v3.oas.annotations.media.Schema(description = "공동제작 전체 모인 금액(원)", example = "374400") long fundedAmount,
                                 @io.swagger.v3.oas.annotations.media.Schema(description = "공동제작 목표 금액(원)", example = "360000") long goalAmount) {}
    public record Item(Long participationId, ParticipationStatus status, Integer boardingNumber, Integer waitingNumber,
                       ProjectSummary project, String countryCode, int quantity, Integer paymentAmount,
                       LocalDateTime paymentDeadline, Integer currentQuantity, Integer goalQuantity,
                       LocalDateTime recruitDeadline, Long paidCount, Long participantCount, String progressNote,
                       LocalDateTime finishedAt, Integer refundAmount, TicketDisplayState displayState,
                       PriceDisplay displayPaymentAmount, PriceDisplay displayRefundAmount,
                       @io.swagger.v3.oas.annotations.media.Schema(description = "상세와 같은 탑승 접수 시각. 대기 탑승은 대기 접수 시각이며 승격 시각과 구분합니다.") LocalDateTime boardedAt) {}
}
