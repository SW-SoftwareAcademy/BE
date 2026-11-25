package com.jogakbo.domain.support.controller;
import com.jogakbo.domain.support.dto.request.SupportInquiryRequests.Answer;
import com.jogakbo.domain.support.service.SupportInquiryService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestController @RequiredArgsConstructor @Validated @RequestMapping("/api/v1/admin/support/inquiries")
@Tag(name="AdminSupportInquiry",description="관리자 고객 문의 운영")
public class AdminSupportInquiryController {
    private final SupportInquiryService service;
    @GetMapping @Operation(summary="고객 문의 목록")
    public BaseResponse<Map<String,Object>> list(@Parameter(hidden=true) @AuthenticationPrincipal Long id,@RequestParam(defaultValue="WAITING") String status,
            @RequestParam(required=false) @Size(max=100) String keyword,@RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size){return BaseResponse.success(service.list(id,true,status,keyword,page,size));}
    @GetMapping("/{inquiryId}") @Operation(summary="고객 문의 상세·답변 초안",description="초안은 편집 가능하며 미확정 환불 정책을 약속하지 않습니다.")
    public BaseResponse<Map<String,Object>> detail(@Parameter(hidden=true) @AuthenticationPrincipal Long id,@PathVariable @Positive Long inquiryId){return BaseResponse.success(service.detail(id,inquiryId,true));}
    @PostMapping("/{inquiryId}/answer") @Operation(summary="고객 문의 답변",description="답변·알림·이메일 기록·감사를 같은 트랜잭션에 저장하고 이메일은 커밋 뒤 발송합니다. 메일 실패는 답변을 되돌리지 않습니다.")
    public BaseResponse<Map<String,Object>> answer(@Parameter(hidden=true) @AuthenticationPrincipal Long id,@PathVariable @Positive Long inquiryId,
            @RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody Answer input){return BaseResponse.success(service.answer(id,inquiryId,key,input));}
}
