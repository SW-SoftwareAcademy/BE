package com.jogakbo.domain.settlement.dto;

import com.jogakbo.domain.settlement.entity.Settlement;
import com.jogakbo.global.common.PageInfo;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class AdminSettlementResponses {
    private AdminSettlementResponses() {}
    public record Page(List<Item> content, PageInfo pageInfo, Map<String,Long> counts) {}
    public record Item(Long settlementId, Long projectId, String artistName, String title, Settlement.Status status,
                       long bankPayoutAmount, LocalDateTime dueAt,
                       @Schema(description="WAITING일 때 D_n/DUE_TODAY/OVERDUE, 그 외 null") String dueState,
                       boolean accountMissing, boolean payoutAccountRegistered, LocalDateTime allCountriesShippedAt,
                       String thumbnailUrl, LocalDateTime accountRequestedAt, LocalDateTime accountRegisteredAt) {}
    public record Detail(Long settlementId, Long projectId, String projectTitle, Settlement.Status status, long version,
                         long grossAmount, BigDecimal feeRate, long feeAmount, long netAmount,
                         ArtistSettlementResponses.Card card, ArtistSettlementResponses.Usdc usdc,
                         ArtistSettlementResponses.BankAccount bankAccount, LocalDateTime dueAt,
                         @Schema(description="WAITING일 때 D_n/DUE_TODAY/OVERDUE, 그 외 null") String dueState,
                         Hold hold, long paidQuantity, Integer unitPrice, LocalDateTime departedAt,
                         LocalDateTime allCountriesShippedAt, Artist artist, PayoutAccount payoutAccount,
                         List<Shipment> shipments, Boolean ledgerReconciled, List<String> allowedActions,
                         long successfulPayoutCount, String thumbnailUrl, LocalDateTime accountRequestedAt,
                         LocalDateTime accountRegisteredAt, LocalDateTime nextAccountRequestAvailableAt) {}
    public record Hold(String reason, LocalDateTime heldAt, Long heldBy, String heldByName) {}
    public record Artist(Long artistId, String name, String verifiedLegalName) {}
    public record PayoutAccount(String bankName, String accountNumberMasked, String holderName,
                                boolean accountAccessRequired, boolean holderNameVerified) {}
    public record Shipment(String countryCode, LocalDateTime shippedAt) {}
    public record Confirmed(Long settlementId, long bankPayoutAmount, LocalDateTime bankPaidAt,
                            Settlement.Status status, Long auditLogId, long version) {}
    public record Held(Long settlementId, Settlement.Status status, String holdReason, LocalDateTime heldAt, long version) {}
    @Schema(name="AdminSettlementReleased")
    public record Released(Long settlementId, Settlement.Status status, String reason, LocalDateTime releasedAt, Long auditLogId, long version) {}
    public record Target(String type, Long id) {}
    public record AccountRequested(Long notificationId, Long artistId, Target target, long version) {}
}
