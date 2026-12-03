package com.jogakbo.domain.member.dto.request;

import com.fasterxml.jackson.annotation.JsonSetter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;

@Getter
public class MemberAddressUpdateRequest {
    private static final String NON_BLANK = "(?s).*\\P{javaWhitespace}.*";

    @Pattern(regexp = NON_BLANK) @Size(max = 30) @Schema(description = "배송지를 구분할 이름", example = "회사")
    private String name;

    @Schema(description = "물건을 받을 사람의 이름")
    @Pattern(regexp = NON_BLANK) @Size(max = 50)
    private String recipientName;

    @Schema(description = "수취인에게 연락할 전화번호")
    @Pattern(regexp = NON_BLANK) @Size(max = 30)
    private String phoneNumber;

    @Pattern(regexp = "[A-Za-z]{2}") @Schema(description = "배송받을 국가의 두 글자 코드", example = "KR")
    private String countryCode;

    @Schema(description = "배송지 기본 주소")
    @Pattern(regexp = NON_BLANK) @Size(max = 255)
    private String address;

    @Size(max = 255) @Schema(description = "건물이나 동·호수 등 상세 주소. null로 상세 주소를 지웁니다.", example = "5층")
    private String addressDetail;

    @Schema(description = "true로 기본 지정, false로 기본 해제. 생략하면 유지하며 기본 배송지가 없어도 됩니다")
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
