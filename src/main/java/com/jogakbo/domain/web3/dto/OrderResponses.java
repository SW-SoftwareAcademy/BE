package com.jogakbo.domain.web3.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;

public final class OrderResponses {
    private OrderResponses() {}

    @Schema(name = "Web3AdminOrder", description = "관리자 운영 폼 진입 전 현재 체인 상태. 조회는 거래를 보내지 않습니다")
    public record AdminOrder(long participationId, String orderId, String state, OffsetDateTime shipDeadline,
                             OffsetDateTime deliveredAt, OffsetDateTime autoConfirmAt,
                             List<String> allowedActions) {}

    @Schema(name = "Web3PaymentRequest")
    public record PaymentRequest(String orderId,
                                 @Schema(description = "USDC 최소 단위 정수 문자열", example = "11500000") String amount,
                                 OffsetDateTime shipDeadline, String escrowAddress,
                                 @Schema(description = "순서대로 실행: USDC approve → 에스크로 deposit") List<String> challengeIds) {}

    /** Web3 서버가 createOrder 와 approve · deposit 챌린지에 그대로 쓰는 주문 조건. */
    @Schema(name = "Web3OrderTerms")
    public record Terms(String orderId, String buyer, String artist, String amount, OffsetDateTime shipDeadline,
                        long shipDeadlineEpochSecond, String escrowAddress, String usdcAddress,
                        @Schema(allowableValues = {"NONE", "CREATED"}) String chainState) {}

    @Schema(name = "Web3Challenge")
    public record Challenge(String challengeId) {}

    @Schema(name = "Web3Dispute")
    public record Dispute(String challengeId, String evidenceId) {}

    @Schema(name = "Web3DisputeEvidence")
    public record Evidence(String evidenceId, Long memberId,
                           @Schema(description = "구매자에게 만든 분쟁 챌린지 ID") String challengeId,
                           String description,
                           @Schema(description = "사진 수. 사진은 …/disputes/{evidenceId}/photos/{0부터} 로 받습니다.") int photoCount,
                           OffsetDateTime createdAt) {}

    @Schema(name = "Web3DeliveryResult")
    public record Delivery(String orderId, @Schema(allowableValues = "SHIPPED") String state,
                           @Schema(description = "체인에 남은 도착 시각(기록 거래의 블록 시각)") OffsetDateTime deliveredAt,
                           @Schema(description = "도착 시각 + 5일. 지나면 자동 구매확정") OffsetDateTime autoConfirmAt,
                           String txHash) {}

    @Schema(name = "Web3OperatorResult")
    public record Operation(String orderId, @Schema(allowableValues = {"SHIPPED", "REFUNDED", "RELEASED"}) String state,
                            String txHash) {}
}
