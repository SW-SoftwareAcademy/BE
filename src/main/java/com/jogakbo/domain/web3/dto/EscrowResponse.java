package com.jogakbo.domain.web3.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.List;

public record EscrowResponse(String orderId,
        @Schema(allowableValues={"NONE","CREATED","FUNDED","SHIPPED","DISPUTED","RELEASED","REFUNDED"}) String state,
        @Schema(description="USDC 최소 단위 정수 문자열(소수6자리)",nullable=true) String amount,
        OffsetDateTime shipDeadline,
        @Schema(description="배송 도착 기록 시각(확인된 이벤트 기준)",nullable=true) OffsetDateTime deliveredAt,
        @Schema(description="도착 시각 + 5일. 지나면 신고할 수 없고 자동 구매확정",nullable=true) OffsetDateTime autoConfirmAt,
        Pending pending, List<Transaction> transactions,List<String> nextActions,
        @Schema(description="예치 뒤 발행된 탑승권 NFT. 예치 전이면 null",nullable=true) BoardingPass boardingPass) {
    public record Pending(String kind,String challengeId,String txHash){}
    @Schema(name="Web3BoardingPass")
    public record BoardingPass(String contractAddress,
                               @Schema(description="주문 ID 의 10진수 문자열") String tokenId,
                               @Schema(description="계약 tokenURI. 비어 있으면 null",nullable=true) String tokenUri){}
    public record Transaction(String kind,String txHash,long blockNumber,OffsetDateTime confirmedAt){}
}
