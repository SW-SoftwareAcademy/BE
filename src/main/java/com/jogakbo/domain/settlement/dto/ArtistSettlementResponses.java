package com.jogakbo.domain.settlement.dto;

import com.jogakbo.domain.translation.dto.TranslationView;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.jogakbo.domain.settlement.entity.Settlement;
import com.jogakbo.global.common.PageInfo;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** 작가 본인 정산 목록·상세 응답. 이전 Map 응답과 같은 JSON 키를 쓴다. */
public final class ArtistSettlementResponses {
    private ArtistSettlementResponses() {}

    @Schema(name = "ArtistSettlementPage")
    public record Page(List<Row> content, PageInfo pageInfo, Summary summary, PayoutDestination payoutDestination) {}

    @Schema(name = "ArtistSettlementRow", description = "공동제작별 정산 행. 정산 생성 전이면 settlementId·netAmount·bankPaidAt·paidQuantity가 null")
    @TranslationView(type="PROJECT",id="projectId",fields={"title"})
    public record Row(@Schema(example = "21") Long projectId, @Schema(example = "5", nullable = true) Long settlementId,
                      @Schema(example = "호작도 스티커 세트") String title,
                      @Schema(description = "NOT_SETTLED(정산 생성 전)/WAITING/ON_HOLD/COMPLETED", example = "WAITING") String status,
                      @Schema(description = "카드 순액(원)", example = "216000", nullable = true) Long netAmount,
                      @Schema(description = "출항(제작 완료) 시각", nullable = true) LocalDateTime departedAt,
                      @Schema(description = "계좌 입금 완료 시각", nullable = true) LocalDateTime bankPaidAt,
                      String thumbnailUrl, @Schema(example = "30", nullable = true) Long paidQuantity,
                      @Schema(description = "공동제작 원본 상태. 정산 status와 별개") com.jogakbo.domain.project.entity.ProjectStatus projectStatus,
                      @Schema(description = "공동제작 진행 표시 상태. 정산 status와 별개") String projectDisplayState) {}

    @Schema(name = "ArtistSettlementSummary")
    public record Summary(@Schema(description = "정산 대기 카드 순액(원)", example = "216000") long waitingAmount,
                          @Schema(description = "선택한 달 정산 완료 카드 순액(원)", example = "414000") long completedAmountForMonth,
                          @Schema(example = "2026-11") String month,
                          @Schema(description = "waitingAmount와 같은 값") long waitingNetAmount,
                          @Schema(description = "completedAmountForMonth와 같은 값") long completedThisMonthNetAmount) {}

    @Schema(name = "ArtistSettlementPayoutDestination")
    public record PayoutDestination(@Schema(example = "국민은행 ****2201", nullable = true) String bankAccountMasked,
                                    @Schema(description = "USDC 지갑은 연동 대기라 null", nullable = true) String walletAddressMasked,
                                    @Schema(example = "INTEGRATION_PENDING") String walletStatus) {}

    @Schema(name = "ArtistSettlementDetail")
    @TranslationView(type="PROJECT",id="projectId",fields={"title=projectTitle"})
    public record Detail(Long settlementId, Long projectId, String projectTitle, Settlement.Status status, long version,
                         @Schema(description = "카드+USDC 결제 총액(원)") long grossAmount,
                         @Schema(description = "카드 정산 수수료율. 체인 USDC 지급에는 적용하지 않음", example = "0.1000") BigDecimal feeRate,
                         @Schema(description = "카드+USDC 수수료(원)") long feeAmount,
                         @Schema(description = "카드 순액(원). 계좌로 보내는 금액") long netAmount,
                         Card card, Usdc usdc,
                         @Schema(description = "정산 계좌. 완료 정산은 완료 당시 스냅샷, 그 외는 현재 등록 계좌. 없으면 null", nullable = true)
                         BankAccount bankAccount,
                         LocalDateTime dueAt,
                         @Schema(description = "WAITING일 때 D_n/DUE_TODAY/OVERDUE, 그 외 null", nullable = true) String dueState,
                         @Schema(nullable = true) Hold hold, long paidQuantity, Integer unitPrice, LocalDateTime departedAt,
                         LocalDateTime allCountriesShippedAt) {}

    @Schema(name = "ArtistSettlementCard")
    public record Card(long grossAmount, long feeAmount, long netAmount, LocalDateTime paidAt, int paymentCount, long quantity) {}

    @Schema(name = "ArtistSettlementUsdc", description = "USDC 정산. 미등록 주문은 INTEGRATION_PENDING, 체인 집계 중 IN_PROGRESS, 대상 주문의 Released가 모두 확인되면 COMPLETED, 전부 환불되면 REFUNDED. payoutAmountUsdc는 확인된 체인 지급액이며 USDC 수수료는0이고 카드 정산과 별개입니다.")
    public record Usdc(long grossAmount, long feeAmount, long netAmount, BigDecimal payoutAmountUsdc, String payoutStatus,
                       @Schema(description = "payoutStatus와 같은 값") String status, LocalDateTime paidAt, String txHash,
                       int paymentCount, long quantity) {}

    @Schema(name = "ArtistSettlementBankAccount")
    public record BankAccount(String bankName, String accountNumberMasked, String holderName, Long version,
                              @Schema(description = "현재 등록 계좌일 때만. 예금주 실명 확인은 하지 않아 false", nullable = true)
                              @JsonInclude(JsonInclude.Include.NON_NULL) Boolean holderNameVerified,
                              @Schema(description = "현재 등록 계좌일 때만", nullable = true)
                              @JsonInclude(JsonInclude.Include.NON_NULL) LocalDateTime registeredAt) {}

    @Schema(name = "ArtistSettlementHold")
    public record Hold(String reason, LocalDateTime heldAt) {}
}
