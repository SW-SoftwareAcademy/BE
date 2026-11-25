package com.jogakbo.domain.project.dto.request;

import jakarta.validation.constraints.*;
import java.util.List;

public record PaymentReminderRequest(@Size(min = 1, max = 100) List<@NotNull @Positive Long> participationIds,
                                     @NotNull @PositiveOrZero Long expectedVersion) {}
