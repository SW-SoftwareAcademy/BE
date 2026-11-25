package com.jogakbo.domain.settlement.dto.request;
import jakarta.validation.constraints.*;
import io.swagger.v3.oas.annotations.media.Schema;

public record PayoutAccountRequest(@NotBlank @Size(max=30) String bankName,
        @NotBlank @Size(max=60) @Schema(description="공백·하이픈 제거 후 숫자 8~20자리. 암호화 저장되며 원문을 반환하지 않습니다.",accessMode=Schema.AccessMode.WRITE_ONLY) String accountNumber,
        @NotBlank @Size(max=30) String holderName, @NotNull @PositiveOrZero Long expectedVersion) {
    @Override public String toString(){return "PayoutAccountRequest[redacted]";}
}
