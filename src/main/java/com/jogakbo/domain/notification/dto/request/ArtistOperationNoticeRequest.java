package com.jogakbo.domain.notification.dto.request;

import com.jogakbo.domain.notification.entity.ArtistOperationNotice;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record ArtistOperationNoticeRequest(
        @Schema(description = "알림 종류 SHIPMENT_DELAY(발송 지연·송장 입력 요청)/PAYMENT_SHORTFALL(결제 미달 안내)/CUSTOM(직접 쓰기)",
                example = "SHIPMENT_DELAY")
        @NotNull ArtistOperationNotice.Type type,
        @Schema(description = "작가에게 보낼 내용 1~500자", example = "미국 배의 발송이 지연됐어요. 송장을 입력해 주세요.")
        @NotBlank @Size(max = 500) String content,
        @Schema(description = "관리자 공동제작 상세(B12)의 version", example = "3")
        @NotNull @PositiveOrZero Long expectedVersion
) {}
