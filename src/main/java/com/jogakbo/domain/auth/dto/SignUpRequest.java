package com.jogakbo.domain.auth.dto;

import com.jogakbo.domain.member.entity.AgeGroup;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.terms.dto.request.AgreementRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Locale;

public record SignUpRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String verificationToken,
        @NotBlank @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,64}$",
                message = "영문과 숫자를 포함한 8~64자 비밀번호가 필요합니다.") String password,
        @NotBlank String passwordConfirm,
        @NotNull MemberType memberType,
        String nickname, String artistName, AgeGroup ageGroup,
        @NotNull @Size(min = 4, max = 4) List<@NotNull @Valid AgreementRequest> agreements,
        @Pattern(regexp = "^[A-Za-z]{2}$") String countryCode,
        @Pattern(regexp = "^[A-Za-z]{2,3}(-[A-Za-z]{2})?$") String preferredLanguage
) {
    public SignUpRequest {
        if (email != null) email = email.trim().toLowerCase(Locale.ROOT);
    }
}
