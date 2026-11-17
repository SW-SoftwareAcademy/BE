package com.jogakbo.domain.notification.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record PushDeviceRequest(
        @Schema(description = "기기 플랫폼", allowableValues = {"IOS", "ANDROID", "WEB"}, example = "ANDROID")
        @NotBlank @Pattern(regexp = "IOS|ANDROID|WEB") String platform,
        @Schema(description = "FCM SDK가 발급한 등록 토큰", example = "example-fcm-token")
        @NotBlank @Size(max = 512) String pushToken
) {
    @Override
    public String toString() {
        return "PushDeviceRequest[platform=" + platform + "]";
    }
}
