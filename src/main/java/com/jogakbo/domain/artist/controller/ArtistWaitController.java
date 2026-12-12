package com.jogakbo.domain.artist.controller;

import com.jogakbo.domain.artist.service.ArtistWaitService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController @RequiredArgsConstructor @RequestMapping("/api/v1/artist-waits")
public class ArtistWaitController {
    private final ArtistWaitService waits;
    @GetMapping @Operation(summary="검색 이름별 작가 기다리기 인원",description="비회원 조회 가능. Unicode NFKC·공백·대소문자를 정규화해 같은 이름을 집계합니다. 활성 USER 신청만 집계하며 신청자 목록은 공개하지 않습니다. 팔로우와 별개입니다.")
    public BaseResponse<ArtistWaitService.Result> get(@Parameter(hidden=true) @AuthenticationPrincipal Long id,@RequestParam String name){return BaseResponse.success(waits.get(id,name));}
    @PutMapping @Operation(summary="작가 기다리기 신청",description="로그인 회원은 같은 검색 이름에 한 번만 신청됩니다. 반복/동시 요청도 중복 집계하지 않습니다. name을 query parameter로 보냅니다.")
    public BaseResponse<ArtistWaitService.Result> put(@Parameter(hidden=true) @AuthenticationPrincipal Long id,@RequestParam String name){return BaseResponse.success(waits.change(id,name,true));}
    @DeleteMapping @Operation(summary="작가 기다리기 취소",description="본인의 신청만 취소. 반복 취소도200이며 다른 회원 신청은 보존합니다.")
    public BaseResponse<ArtistWaitService.Result> delete(@Parameter(hidden=true) @AuthenticationPrincipal Long id,@RequestParam String name){return BaseResponse.success(waits.change(id,name,false));}
}
