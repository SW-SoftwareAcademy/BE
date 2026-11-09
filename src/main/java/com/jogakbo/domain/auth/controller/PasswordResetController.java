package com.jogakbo.domain.auth.controller;

import com.jogakbo.domain.auth.dto.request.*;
import com.jogakbo.domain.auth.service.PasswordResetService;
import com.jogakbo.global.common.BaseResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class PasswordResetController {
    private final PasswordResetService service;

    @PostMapping("/password-reset-requests")
    public BaseResponse<PasswordResetService.SendResponse> request(@Valid @RequestBody PasswordResetMailRequest request) {
        return BaseResponse.success(service.request(request.email()));
    }

    @PostMapping("/password-reset-tokens/verify")
    public BaseResponse<PasswordResetService.VerifyResponse> verify(@Valid @RequestBody PasswordResetVerifyRequest request) {
        return BaseResponse.success(service.verify(request.token()));
    }

    @PostMapping("/password-resets")
    public BaseResponse<PasswordResetService.ResetResponse> reset(@Valid @RequestBody PasswordResetRequest request) {
        return BaseResponse.success(service.reset(request));
    }
}

