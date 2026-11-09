package com.jogakbo.domain.auth.controller;

import com.jogakbo.domain.auth.service.AvailabilityService;
import com.jogakbo.domain.auth.service.TermsService;
import com.jogakbo.global.common.BaseResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.Locale;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class SignupMetadataController {
    private final AvailabilityService availabilityService;
    private final TermsService termsService;

    @GetMapping("/check-email")
    public BaseResponse<AvailabilityService.EmailAvailability> checkEmail(@Valid @ModelAttribute EmailQuery query) {
        return BaseResponse.success(availabilityService.checkEmail(query.email()));
    }

    @GetMapping("/check-nickname")
    public BaseResponse<AvailabilityService.NameAvailability> checkNickname(@RequestParam String nickname) {
        return BaseResponse.success(availabilityService.checkNickname(nickname));
    }

    @GetMapping("/check-artist-name")
    public BaseResponse<AvailabilityService.ArtistNameAvailability> checkArtistName(@RequestParam String artistName) {
        return BaseResponse.success(availabilityService.checkArtistName(artistName));
    }

    @GetMapping("/terms")
    public BaseResponse<TermsService.TermsResponse> terms() {
        return BaseResponse.success(termsService.getTerms());
    }

    public record EmailQuery(@NotBlank @Email @Size(max = 254) String email) {
        public EmailQuery {
            if (email != null) email = email.trim().toLowerCase(Locale.ROOT);
        }
    }
}
