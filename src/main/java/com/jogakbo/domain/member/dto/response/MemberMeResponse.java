package com.jogakbo.domain.member.dto.response;

import com.jogakbo.domain.member.entity.AgeGroup;
import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberAddress;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.artist.entity.ArtistRequest;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

public record MemberMeResponse(Long memberId, String email, MemberType memberType, String nickname,
                               String profileImageUrl, AgeGroup ageGroup, String countryCode,
                               String preferredLanguage, String displayCurrency, LocalDateTime joinedAt, ArtistStatus artistStatus,
                               DefaultAddress defaultAddress, Summary summary, PendingPayment pendingPayment,
                               Long artistId, ArtistApplication artistApplication) {
    public static MemberMeResponse from(Member member, String profileImageUrl, DefaultAddress defaultAddress,
                                        Summary summary, PendingPayment pendingPayment, Long artistId,
                                        ArtistApplication artistApplication) {
        return new MemberMeResponse(member.getId(), member.getEmail(), member.getMemberType(),
                member.getNickname(), profileImageUrl, member.getAgeGroup(), member.getCountryCode(),
                member.getPreferredLanguage(), member.getDisplayCurrency(), member.getCreatedAt(),
                member.getArtistStatus(), defaultAddress, summary, pendingPayment, artistId, artistApplication);
    }

    public record Summary(long followingCount, long pastParticipationCount,
                          @Schema(description = "취소한 응답을 제외한 내 수요조사 응답 수", example = "2") long surveyResponseCount,
                          @Schema(description = "내가 보낸 굿즈 제안 수", example = "3") long proposalCount) {}

    public record PendingPayment(Long participationId, String projectTitle, LocalDateTime paymentDeadline) {}

    public record ArtistApplication(ArtistRequest.Status status, LocalDateTime appliedAt) {}

    public record DefaultAddress(Long addressId, String summary) {
        public static DefaultAddress from(MemberAddress address) {
            return new DefaultAddress(address.getId(), address.getAddress().lines()
                    .map(String::strip).filter(line -> !line.isEmpty())
                    .collect(java.util.stream.Collectors.joining(" ")));
        }
    }
}
