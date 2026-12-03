package com.jogakbo.domain.web3.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public final class Web3Requests {
    private Web3Requests() {}

    @Schema(name = "Web3EmailOtpRequest")
    public record EmailOtp(@Schema(example = "fan.jp@example.com") String email,
                           @Schema(description = "앱 SDK의 getDeviceId() 값") String deviceId) {}

    @Schema(name = "Web3WalletReport")
    public record WalletReport(String address, @Schema(example = "BASE-SEPOLIA") String blockchain) {}

    @Schema(name = "Web3ShipmentRequest")
    public record Shipment(@Schema(example = "EMS") String carrier, @Schema(example = "EE123456789KR") String trackingNumber,
                           @Schema(example = "2026-12-10T10:00:00+09:00") String pickedUpAt) {}

    @Schema(name = "Web3DeliveryRequest")
    public record Delivery(@Schema(example = "EMS") String carrier, @Schema(example = "EE123456789KR") String trackingNumber,
                           @Schema(description = "택배 조회의 배달 완료 시각(미래 불가)", example = "2026-12-15T10:00:00+09:00") String deliveredAt) {}

    @Schema(name = "Web3ResolutionRequest")
    public record Resolution(Boolean refundToBuyer, @Schema(description = "판정 사유(500자 이하). 체인에 기록됩니다.") String reason) {}
}
