package com.jogakbo.domain.project.dto.request;

import jakarta.validation.constraints.*;

public record ProjectShipmentRequest(@NotBlank @Size(max = 50) String carrier,
                                     @NotBlank @Size(max = 50) String trackingNumber,
                                     @Size(max = 500) String trackingUrl,
                                     @NotNull @PositiveOrZero Long expectedVersion) {}
