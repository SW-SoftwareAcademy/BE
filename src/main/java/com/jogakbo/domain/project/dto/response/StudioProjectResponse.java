package com.jogakbo.domain.project.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectCountry;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.global.common.PageInfo;
import com.jogakbo.global.common.PageResponse;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class StudioProjectResponse {
    private StudioProjectResponse() {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Search(List<Item> content, PageInfo pageInfo, Map<String, Long> counts) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Item(String type, Long id, String title, String goodsType, ProjectStatus status, String displayState,
                       long fundedAmount, long goalAmount, long participantCount, long paidCount,
                       LocalDateTime paymentDeadline, boolean shipmentPending, String thumbnailUrl,
                       Long artistId, String artistName, Long achievementRate, LocalDate expectedShippingDate,
                       List<String> attentionReasons) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Detail(Long projectId, ProjectStatus status, long version, String title, int unitPrice,
                         long goalAmount, int currentQuantity, long participantCount, long paidCount, long pendingCount,
                         long waitingCount, LocalDateTime paymentDeadline, LocalDateTime departedAt,
                         LocalDate expectedShippingDate, List<Country> countries, List<String> allowedActions,
                         Production production, String thumbnailUrl, String goodsType, Integer maxQuantityPerPerson,
                         long fundedAmount, LocalDateTime fundingEndAt, List<Project.PriceTier> priceTiers, long paidQuantity,
                         RecruitmentDecision recruitmentDecision, Artist artist, List<String> attentionReasons,
                         PaymentSummary paymentSummary, PageResponse<Participant> pendingParticipants, List<History> history) {}

    public record Country(String countryCode, int quantity, int participantCount, String shipmentStatus,
                          String carrier, String trackingNumber, String trackingUrl, LocalDateTime shippedAt,
                          int feePerUnit, ProjectCountry.ShippingTier nextShippingTier) {}
    public record Production(LocalDateTime startedAt, LocalDateTime sampleCompletedAt, boolean canShip) {}
    public record RecruitmentDecision(String status, LocalDateTime decideBy) {}
    public record Artist(Long artistId, String name) {}
    public record PaymentSummary(long cardAmount, long usdcAmountKrw) {}
    public record History(String action, LocalDateTime occurredAt) {}
    public record Participant(Long participationId, String nickname, String countryCode, int quantity, LocalDateTime boardedAt,
                              Participation.Type type, ParticipationStatus status, ParticipationPayment.Status paymentStatus) {}
}
