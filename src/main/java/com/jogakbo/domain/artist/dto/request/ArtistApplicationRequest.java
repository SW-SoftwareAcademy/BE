package com.jogakbo.domain.artist.dto.request;

import com.jogakbo.domain.artist.dto.request.ArtistSearchRequest.Genre;
import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.terms.dto.request.AgreementRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ArtistApplicationRequest(
        @Schema(description = "신청할 작가 활동명") @NotBlank String artistName,
        @Schema(description = "인증 코드를 확인할 공개 SNS 링크") @Size(max = 255) String snsUrl,
        @Schema(description = "심사에 사용할 포트폴리오 링크") @Size(max = 255) String portfolioUrl,
        @Schema(description = "미리 업로드한 ARTIST_PORTFOLIO 파일 ID 목록") @Size(max = 3) List<@NotNull @Positive Long> portfolioFileIds,
        @Schema(description = "작가 신청 화면에 표시된 약관별 동의 여부") @NotNull @Size(min = 4, max = 4) List<@NotNull @Valid AgreementRequest> agreements,
        @Schema(description = "로마자로 표기한 활동명") @Size(max = 50) String romanizedName,
        @Schema(description = "작가의 주요 작업 장르") @Size(max = 2) List<@NotNull Genre> genres,
        @Schema(description = "작가 소개 문구") @Size(max = 2000) String introduction,
        @Schema(description = "프로필에 공개할 커뮤니티 채널") Artist.Channels channels
) {}
