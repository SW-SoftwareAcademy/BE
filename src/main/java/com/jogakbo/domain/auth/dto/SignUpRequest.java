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
        @Schema(description = "인증을 완료한 이메일 주소") @NotBlank @Email @Size(max = 254) String email,
        @Schema(description = "이메일 인증 확인 응답의 가입용 토큰", requiredMode = Schema.RequiredMode.REQUIRED) String verificationToken,
        @Schema(description = "영문과 숫자를 포함한 8~64자 비밀번호") @NotBlank @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,64}$",
                message = "영문과 숫자를 포함한 8~64자 비밀번호가 필요합니다.") String password,
        @Schema(description = "password와 같은 값") @NotBlank String passwordConfirm,
        @Schema(description = "가입 유형. FAN 또는 ARTIST를 선택합니다.") @NotNull MemberType memberType,
        @Schema(description = "FAN 가입에 사용할 닉네임") String nickname,
        @Schema(description = "ARTIST 가입에 사용할 활동명") String artistName,
        @Schema(description = "FAN 가입에 필요한 연령대") AgeGroup ageGroup,
        @Schema(description = "가입 화면에 표시된 약관별 동의 여부") @NotNull @Size(min = 4, max = 4) List<@NotNull @Valid AgreementRequest> agreements,
        @Schema(description = "가입자의 두 글자 국가 코드") @Pattern(regexp = "^[A-Za-z]{2}$") String countryCode,
        @Schema(description = "서비스에서 사용할 언어 코드") @Pattern(regexp = "^[A-Za-z]{2,3}(-[A-Za-z]{2})?$") String preferredLanguage
) {
    public SignUpRequest {
        if (email != null) email = email.trim().toLowerCase(Locale.ROOT);
    }
}
