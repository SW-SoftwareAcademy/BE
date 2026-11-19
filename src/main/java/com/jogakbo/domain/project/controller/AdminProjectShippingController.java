package com.jogakbo.domain.project.controller;

import com.jogakbo.domain.project.dto.request.ShippingPolicyUpdate;
import com.jogakbo.domain.project.service.ProjectShippingPolicies;
import com.jogakbo.global.common.BaseResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/operation-settings")
public class AdminProjectShippingController {
    private final ProjectShippingPolicies policies;

    @GetMapping
    public BaseResponse<ProjectShippingPolicies.View> view(@AuthenticationPrincipal Long adminId) {
        return BaseResponse.success(policies.view(adminId));
    }

    @PatchMapping("/shipping")
    public BaseResponse<ProjectShippingPolicies.Saved> update(@AuthenticationPrincipal Long adminId,
                                                              @Valid @RequestBody ShippingPolicyUpdate input) {
        return BaseResponse.success(policies.update(adminId, input));
    }
}
