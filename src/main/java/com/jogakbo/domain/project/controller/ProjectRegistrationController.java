package com.jogakbo.domain.project.controller;

import com.jogakbo.domain.project.dto.request.ProjectRegistration;
import com.jogakbo.domain.project.dto.response.ProjectRegistered;
import com.jogakbo.domain.project.service.ProjectRegistrationService;
import com.jogakbo.global.common.BaseResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/projects")
@RequiredArgsConstructor
public class ProjectRegistrationController {
    private final ProjectRegistrationService registrations;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BaseResponse<ProjectRegistered> register(@AuthenticationPrincipal Long memberId,
                                                    @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                                    @Valid @RequestBody ProjectRegistration input) {
        return BaseResponse.success(registrations.register(memberId, key, input));
    }
}
