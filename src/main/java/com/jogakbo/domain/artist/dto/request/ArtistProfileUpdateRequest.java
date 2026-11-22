package com.jogakbo.domain.artist.dto.request;

import com.jogakbo.domain.artist.dto.request.ArtistSearchRequest.Genre;
import com.jogakbo.domain.artist.entity.Artist.CharacterProfile;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ArtistProfileUpdateRequest(
        @Schema(description = "내 작가 프로필에서 조회한 version 값") @NotNull @PositiveOrZero Long expectedVersion,
        @Schema(description = "심사를 요청할 새 활동명") String artistName,
        @Schema(description = "로마자로 표기한 활동명") @Size(max = 50) String romanizedName,
        @Schema(description = "프로필에 공개할 작가 소개") @Size(max = 2000) String introduction,
        @Schema(description = "작품 세계관 소개") @Size(max = 2000) String worldview,
        @Schema(description = "프로필에 공개할 캐릭터 목록") @Size(max = 5) List<@NotNull CharacterProfile> characters,
        @Schema(description = "작가의 주요 작업 장르") @Size(max = 2) List<@NotNull Genre> genres,
        @Schema(description = "수정할 커뮤니티 채널") ChannelChanges channels,
        @Schema(description = "업로드한 ARTIST_PROFILE_IMAGE 파일 ID. null로 사진을 해제합니다.") @Positive Long profileImageFileId,
        @Schema(description = "업로드한 ARTIST_COVER_IMAGE 파일 ID. null로 사진을 해제합니다.") @Positive Long coverImageFileId
) {
    public record ChannelChanges(
            @Schema(description = "수정할 디스코드 채널 정보") ChannelUrl discord,
            @Schema(description = "수정할 카카오톡 오픈채팅 채널 정보") ChannelUrl kakaoOpenChat
    ) {}
    public record ChannelUrl(
            @Schema(description = "연결할 채널 링크") String url
    ) {}
}
