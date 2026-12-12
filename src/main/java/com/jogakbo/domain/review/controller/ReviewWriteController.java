package com.jogakbo.domain.review.controller;

import com.jogakbo.domain.review.dto.ReviewSubmission.*;
import com.jogakbo.domain.review.service.ReviewWriteService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController @RequiredArgsConstructor @Validated @RequestMapping("/api/v1/participations/{participationId}/review")
public class ReviewWriteController {
    private final ReviewWriteService reviews;
    @GetMapping @Operation(summary="본인 뱃표 후기 작성 상태",description="재시작 후 서버 작성 상태를 복구합니다. written/canWrite를 사용하며 타인뱃표는404입니다.")
    public BaseResponse<State> get(@Parameter(hidden=true) @AuthenticationPrincipal Long id,@PathVariable @Positive Long participationId){return BaseResponse.success(reviews.get(id,participationId));}
    @PostMapping @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    @Operation(summary="탑승 후기 저장",description="수령완료한 본인의 PAID 뱃표당1개. 본문10~500자/사진0~5개/기존한국어평가선택값을보냅니다. 동일본문재전송은같은reviewId,다른본문중복은409. 작가알림전송은포함하지않습니다.")
    public BaseResponse<State> post(@Parameter(hidden=true) @AuthenticationPrincipal Long id,@PathVariable @Positive Long participationId,@Valid @RequestBody Create request){return BaseResponse.success(reviews.create(id,participationId,request));}
}
