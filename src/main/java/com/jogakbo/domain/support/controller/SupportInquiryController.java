package com.jogakbo.domain.support.controller;
import com.jogakbo.domain.support.dto.request.SupportInquiryRequests.Create;
import com.jogakbo.domain.support.service.SupportInquiryService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.support.dto.SupportInquiryResponses;
@RestController @RequiredArgsConstructor @Validated @RequestMapping("/api/v1/support/inquiries")
@Tag(name="SupportInquiry",description="팬·작가 본인 고객센터 문의")
public class SupportInquiryController {
    private final ObjectMapper json;
    private final SupportInquiryService service;
    @PostMapping @ResponseStatus(HttpStatus.CREATED) @Operation(summary="고객센터 문의 작성",description="답변 대기는 회원당 5건. SHIPPING/SETTLEMENT/PAYMENT만 허용하며 정산 문의는 작가만 가능합니다.")
    public BaseResponse<SupportInquiryResponses.Created> create(@Parameter(hidden=true) @AuthenticationPrincipal Long id,
            @RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody Create input){return BaseResponse.success(json.convertValue(service.create(id,key,input), SupportInquiryResponses.Created.class));}
    @GetMapping("/me") @Operation(summary="내 고객센터 문의 목록")
    public BaseResponse<SupportInquiryResponses.Page> list(@Parameter(hidden=true) @AuthenticationPrincipal Long id,@RequestParam(defaultValue="ALL") String status,
            @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size){return BaseResponse.success(json.convertValue(service.list(id,false,status,null,page,size), SupportInquiryResponses.Page.class));}
    @GetMapping("/{inquiryId}") @Operation(summary="내 고객센터 문의·답변 상세")
    public BaseResponse<SupportInquiryResponses.Detail> detail(@Parameter(hidden=true) @AuthenticationPrincipal Long id,@PathVariable @Positive Long inquiryId){return BaseResponse.success(json.convertValue(service.detail(id,inquiryId,false), SupportInquiryResponses.Detail.class));}
}
