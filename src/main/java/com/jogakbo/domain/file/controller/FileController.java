package com.jogakbo.domain.file.controller;

import com.jogakbo.domain.file.dto.response.FileUploadResponse;
import com.jogakbo.domain.file.service.ProfileFileService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.exception.InvalidInputException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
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

    @Operation(summary = "프로필 사진 업로드", description = "JPG·PNG 파일 한 개를 10MB까지 올립니다.")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public BaseResponse<FileUploadResponse> upload(@AuthenticationPrincipal Long memberId,
                                                   @RequestPart("file") MultipartFile file,
                                                   @Parameter(example = "PROFILE_IMAGE") @RequestParam String purpose,
                                                   MultipartHttpServletRequest request) {
        if (request.getMultiFileMap().size() != 1 || request.getFiles("file").size() != 1) {
            throw new InvalidInputException("file: 파일을 하나만 첨부해 주세요.");
        }
        return BaseResponse.success(profileFiles.upload(memberId, purpose, file));
    }

    @Operation(summary = "프로필 이미지 조회")
    @SecurityRequirements
    @GetMapping("/{storageKey}")
    public ResponseEntity<Resource> read(@PathVariable String storageKey) {
        ProfileFileService.ImageContent image = profileFiles.read(storageKey);
        return ResponseEntity.ok().contentType(image.contentType()).contentLength(image.size())
                .cacheControl(CacheControl.noStore()).body(image.resource());
    }
}
