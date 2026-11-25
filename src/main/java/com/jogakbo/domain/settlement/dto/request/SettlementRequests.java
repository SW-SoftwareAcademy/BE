package com.jogakbo.domain.settlement.dto.request;
import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
public final class SettlementRequests {
    private SettlementRequests(){}
    public record Confirm(@NotNull @AssertTrue Boolean bankTransferConfirmed,LocalDateTime paidAt,@NotNull @PositiveOrZero Long expectedVersion){}
    public record Hold(@NotBlank @Size(max=500) String reason,@NotNull @PositiveOrZero Long expectedVersion){}
    public record AccountRequest(@NotNull @PositiveOrZero Long expectedVersion){}
}
