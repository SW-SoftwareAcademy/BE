package com.jogakbo.domain.auth.dto.request;

import com.jogakbo.domain.member.entity.AgeGroup;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.terms.dto.request.AgreementRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

public record GoogleSignupRequest(
        @NotBlank String signupToken,
        @NotNull MemberType memberType,
        String nickname, String artistName, AgeGroup ageGroup,
        @NotNull @Size(min = 4, max = 4) List<@NotNull @Valid AgreementRequest> agreements,
        @Pattern(regexp = "^[A-Za-z]{2}$") String countryCode,
        @Pattern(regexp = "^[A-Za-z]{2,3}(-[A-Za-z]{2})?$") String preferredLanguage
) {}
