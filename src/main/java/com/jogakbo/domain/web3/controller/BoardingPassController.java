package com.jogakbo.domain.web3.controller;

import com.jogakbo.domain.web3.dto.BoardingPassMetadata;
import com.jogakbo.domain.web3.service.BoardingPassService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/web3/passes")
@Tag(name = "Web3BoardingPass", description = "안전결제 탑승권 NFT 메타데이터(공개)")
public class BoardingPassController {
    private final BoardingPassService passes;

    @GetMapping("/{tokenId}")
    @SecurityRequirements
    @Operation(summary = "탑승권 NFT 메타데이터", description = "로그인 없이 ERC-721 메타데이터 JSON 을 그대로 돌려줍니다. tokenId 는 주문 ID 의 10진수입니다. 형식이 틀리거나 예치 전 주문이면 404 WEB3_404_01(공통 오류 응답)입니다.")
    public ResponseEntity<BoardingPassMetadata> metadata(@PathVariable String tokenId) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "public, max-age=60")
                .contentType(MediaType.APPLICATION_JSON).body(passes.metadata(tokenId));
    }
}
