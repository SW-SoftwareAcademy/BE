package com.jogakbo.domain.file.controller;

import com.jogakbo.domain.file.dto.response.FileUploadResponse;
import com.jogakbo.domain.file.service.ProfileFileService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.exception.InvalidInputException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

@Tag(name = "Files", description = "파일")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/files")
public class FileController {
    private final ProfileFileService profileFiles;

    @Operation(summary = "파일 업로드",
            description = "이미지는 JPG·PNG 10MB까지, 비공개 포트폴리오는 JPG·PNG·PDF 50MB까지 한 개씩 올립니다. PNG는 가로·세로 각각 4096px 이하입니다.")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public BaseResponse<FileUploadResponse> upload(@AuthenticationPrincipal Long memberId,
                                                   @Parameter(description = "업로드할 파일 1개")
                                                   @RequestPart("file") MultipartFile file,
                                                   @Parameter(description = "파일을 사용할 곳에 맞는 업로드 용도", schema = @Schema(allowableValues = {"PROFILE_IMAGE", "ARTIST_PROFILE_IMAGE", "ARTIST_COVER_IMAGE", "PROJECT_IMAGE", "POST_IMAGE", "REVIEW_IMAGE", "ARTIST_PORTFOLIO"},
                                                           defaultValue = "PROFILE_IMAGE"))
                                                   @RequestParam String purpose,
                                                   MultipartHttpServletRequest request) {
        if (request.getMultiFileMap().size() != 1 || request.getFiles("file").size() != 1) {
            throw new InvalidInputException("file: 파일을 하나만 첨부해 주세요.");
        }
        return BaseResponse.success(profileFiles.upload(memberId, purpose, file));
    }

    @Operation(summary = "이미지 파일 조회",
            description = "앱이 업로드 응답의 url로 이미지를 표시할 때 사용합니다. JPG 또는 PNG 파일을 반환합니다.")
    @SecurityRequirements
    @GetMapping("/{storageKey}")
    public ResponseEntity<Resource> read(
            @Parameter(description = "업로드 응답 url에서 마지막 / 뒤의 파일명입니다. .jpg 또는 .png 확장자까지 입력합니다.")
            @PathVariable String storageKey) {
        ProfileFileService.FileContent image = profileFiles.read(storageKey);
        return ResponseEntity.ok().contentType(image.contentType()).contentLength(image.size())
                .cacheControl(CacheControl.noStore()).body(image.resource());
    }
}
