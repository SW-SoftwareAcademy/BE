package com.jogakbo.domain.member.dto.request;

import com.fasterxml.jackson.annotation.JsonSetter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;

@Getter
public class MemberAddressUpdateRequest {
    private static final String NON_BLANK = "(?s).*\\P{javaWhitespace}.*";

    @Pattern(regexp = NON_BLANK) @Size(max = 30) @Schema(example = "회사")
    private String name;

    @Pattern(regexp = NON_BLANK) @Size(max = 50)
    private String recipientName;

    @Pattern(regexp = NON_BLANK) @Size(max = 30)
    private String phoneNumber;

    @Pattern(regexp = "[A-Za-z]{2}") @Schema(example = "KR")
    private String countryCode;

    @Pattern(regexp = NON_BLANK) @Size(max = 255)
    private String address;

    @Size(max = 255) @Schema(example = "5층")
    private String addressDetail;

    private Boolean isDefault;

    @Getter(lombok.AccessLevel.NONE)
    private boolean addressDetailPresent;

    @JsonSetter
    public void setAddressDetail(String addressDetail) {
        this.addressDetail = addressDetail;
        addressDetailPresent = true;
    }

    public boolean hasAddressDetail() {
        return addressDetailPresent;
    }
}
