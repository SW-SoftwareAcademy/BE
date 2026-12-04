package com.jogakbo.domain.web3.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** ERC-721 메타데이터. 지갑 · 마켓이 그대로 읽으므로 공통 응답 껍데기를 씌우지 않는다. */
@Schema(name = "Web3BoardingPassMetadata")
public record BoardingPassMetadata(String name, String description,
                                   @Schema(description = "공동제작 대표 이미지 주소. 없으면 탑승권 SVG data URI") String image,
                                   List<Attribute> attributes) {
    @Schema(name = "Web3BoardingPassAttribute")
    public record Attribute(@JsonProperty("trait_type") String traitType, Object value) {}
}
