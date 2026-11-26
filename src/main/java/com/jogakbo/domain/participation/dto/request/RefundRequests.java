package com.jogakbo.domain.participation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

import java.time.LocalDateTime;

public final class RefundRequests {
    private RefundRequests() {}

    @Schema(description = "환불 계좌 입력 요청. 자동 카드 환불이 실패했거나(ACTION_REQUIRED) USDC 대체 환불을 기다리는(INTEGRATION_PENDING) 건에 보낼 수 있습니다.")
    public record AccountRequest(
            @NotNull @PositiveOrZero @Schema(description = "결제 상세 refund.version", example = "2") Long expectedVersion) {}

    @Schema(description = "팬 환불 계좌 제출. 관리자가 계좌 입력을 요청한 뒤(ACCOUNT_REQUESTED)부터 환불 완료 전까지 고칠 수 있습니다.")
    public record AccountSubmission(
            @NotBlank @Size(max = 30) @Schema(example = "국민은행") String bankName,
            @NotBlank @Size(max = 60) @Schema(description = "공백·하이픈 제거 후 숫자 8~20자리. 암호화 저장되며 원문을 반환하지 않습니다.",
                    accessMode = Schema.AccessMode.WRITE_ONLY, example = "123456-01-234567") String accountNumber,
            @NotBlank @Size(max = 30) @Schema(example = "사쿠라") String holderName,
            @NotNull @PositiveOrZero @Schema(description = "결제 정보 refund.version", example = "3") Long expectedVersion) {
        @Override public String toString() { return "AccountSubmission[redacted]"; }
    }

    @Schema(description = "관리자 계좌이체 환불 완료 기록. 팬이 계좌를 제출한(ACCOUNT_SUBMITTED) 건만 기록할 수 있습니다.")
    public record BankRefund(
            @NotNull @AssertTrue @Schema(description = "실제 이체를 확인했는지", example = "true") Boolean bankTransferConfirmed,
            @Schema(description = "이체 시각. 생략하면 기록 시각. 미래 시각 불가", example = "2026-11-26T10:30:00") LocalDateTime transferredAt,
            @Size(max = 500) @Schema(description = "운영 메모(선택)", example = "국민은행 이체 완료") String memo,
            @NotNull @PositiveOrZero @Schema(description = "결제 상세 refund.version", example = "4") Long expectedVersion) {}
}
