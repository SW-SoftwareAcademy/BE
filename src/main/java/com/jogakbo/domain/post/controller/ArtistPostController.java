package com.jogakbo.domain.post.controller;

import com.jogakbo.domain.post.dto.request.PostCreateRequest;
import com.jogakbo.domain.post.service.ArtistPostService;
import com.jogakbo.global.common.BaseResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/posts")
public class ArtistPostController {
    private final ArtistPostService posts;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BaseResponse<ArtistPostService.Created> create(@AuthenticationPrincipal Long memberId,
                                                          @Valid @RequestBody PostCreateRequest request) {
        return BaseResponse.success(posts.create(memberId, request));
    }
}
