package com.jogakbo.domain.web3.controller;

import com.jogakbo.domain.web3.dto.OrderResponses;
import com.jogakbo.domain.web3.dto.Web3Requests;
import com.jogakbo.domain.web3.service.DisputeEvidenceQueryService;
import com.jogakbo.domain.web3.service.EscrowOperatorService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/web3/admin/orders/{participationId}")
@Tag(name = "Web3Admin", description = "안전결제 운영 기록 (관리자)")
public class Web3AdminController {
    private final EscrowOperatorService service;
    private final DisputeEvidenceQueryService evidences;
    private final com.jogakbo.domain.web3.service.AdminEscrowQueryService queries;

    @GetMapping
    @Operation(summary = "관리자 안전결제 주문 조회", description = "폼 진입 전에 사용합니다. 뱃표·등록 주문·체인 주문이 없으면 404입니다. 현재 체인 조건이 저장 조건과 다르면 409, 조회 불가는 503입니다. allowedActions는 현재 상태와 기한 기준이며 실행 시 다시 검증합니다.")
    public BaseResponse<OrderResponses.AdminOrder> get(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @PathVariable String participationId) {
        return BaseResponse.success(queries.get(adminId, Web3Paths.participationId(participationId)));
    }

    @PostMapping("/shipment")
    @Operation(summary = "집화 확인 기록", description = "FUNDED 이고 발송 기한 안일 때 운영 지갑으로 confirmShipment 를 보내고 확정 뒤 응답합니다.")
    public BaseResponse<OrderResponses.Operation> shipment(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @PathVariable String participationId,
            @RequestHeader(value = Web3Paths.IDEMPOTENCY_KEY, required = false) String key,
            @RequestBody Web3Requests.Shipment request) {
        return BaseResponse.success(service.shipment(adminId, Web3Paths.participationId(participationId), key, request));
    }

    @PostMapping("/delivery")
    @Operation(summary = "배송 도착 기록", description = "SHIPPED 이고 아직 도착 기록이 없을 때 운영 지갑으로 confirmDelivery 를 보내고 확정 뒤 응답합니다. 이때부터 5일의 구매확정 기간이 시작됩니다.")
    public BaseResponse<OrderResponses.Delivery> delivery(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @PathVariable String participationId,
            @RequestHeader(value = Web3Paths.IDEMPOTENCY_KEY, required = false) String key,
            @RequestBody Web3Requests.Delivery request) {
        return BaseResponse.success(service.delivery(adminId, Web3Paths.participationId(participationId), key, request));
    }

    @PostMapping("/auto-confirmation")
    @Operation(summary = "자동 구매확정 실행", description = "도착 기록 후 구매확정 기간이 지난(최신 블록 시각 기준) SHIPPED 주문의 releaseAfterConfirmWindow 를 보냅니다. 본문은 없습니다.")
    public BaseResponse<OrderResponses.Operation> autoConfirmation(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @PathVariable String participationId,
            @RequestHeader(value = Web3Paths.IDEMPOTENCY_KEY, required = false) String key) {
        return BaseResponse.success(service.autoConfirm(adminId, Web3Paths.participationId(participationId), key));
    }

    @PostMapping("/resolution")
    @Operation(summary = "분쟁 판정", description = "DISPUTED 상태에서 운영 지갑으로 resolveDispute 를 보냅니다. 환불 여부와 사유(500자 이하)가 필수입니다.")
    public BaseResponse<OrderResponses.Operation> resolution(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @PathVariable String participationId,
            @RequestHeader(value = Web3Paths.IDEMPOTENCY_KEY, required = false) String key,
            @RequestBody Web3Requests.Resolution request) {
        return BaseResponse.success(service.resolve(adminId, Web3Paths.participationId(participationId), key, request));
    }

    @GetMapping("/disputes")
    @Operation(summary = "분쟁 증빙 목록", description = "구매자가 분쟁 챌린지를 만들며 올린 설명과 사진 수를 오래된 순으로 돌려줍니다. 앱에서 승인하지 않은 시도의 증빙도 포함하며, 실제 분쟁 상태는 판정 API가 체인에서 확인합니다.")
    public BaseResponse<List<OrderResponses.Evidence>> disputes(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @PathVariable String participationId) {
        return BaseResponse.success(evidences.list(adminId, Web3Paths.participationId(participationId)));
    }

    @GetMapping("/disputes/{evidenceId}/photos/{index}")
    @Operation(summary = "분쟁 증빙 사진", description = "사진 원본(jpeg · png · webp · heic)을 돌려줍니다. index 는 0부터입니다. 관리자 토큰이 필요하므로 이미지 주소를 그대로 열 수 없고 인증 헤더를 붙여 받아야 합니다.")
    @ApiResponse(responseCode = "200", description = "사진 원본",
            content = @Content(mediaType = "image/*", schema = @Schema(type = "string", format = "binary")))
    public ResponseEntity<Resource> disputePhoto(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @PathVariable String participationId, @PathVariable String evidenceId, @PathVariable String index) {
        var photo = evidences.photo(adminId, Web3Paths.participationId(participationId), evidenceId,
                Web3Paths.photoIndex(index));
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(photo.contentType()))
                .cacheControl(CacheControl.noStore()).header("X-Content-Type-Options", "nosniff").body(photo.resource());
    }
}
