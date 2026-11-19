package com.jogakbo.domain.project.controller;

import com.jogakbo.domain.project.dto.request.ProjectShipmentRequest;
import com.jogakbo.domain.project.service.ProjectShipmentService;
import com.jogakbo.global.common.BaseResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/projects/{projectId}/countries/{countryCode}/shipment")
public class ProjectShipmentController {
    private final ProjectShipmentService shipments;

    @PostMapping
    public BaseResponse<ProjectShipmentService.Result> ship(@AuthenticationPrincipal Long memberId,
            @PathVariable Long projectId, @PathVariable String countryCode,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody ProjectShipmentRequest input) {
        return BaseResponse.success(shipments.ship(memberId, projectId, countryCode, key, input));
    }
}
