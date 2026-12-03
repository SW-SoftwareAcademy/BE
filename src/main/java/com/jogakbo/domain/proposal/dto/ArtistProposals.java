package com.jogakbo.domain.proposal.dto;

import com.jogakbo.domain.translation.dto.TranslationView;
import com.jogakbo.domain.project.dto.request.ProjectRegistration.GoodsType;
import com.jogakbo.domain.proposal.entity.GoodsProposal;
import com.jogakbo.global.common.PageInfo;
import com.jogakbo.global.exception.InvalidInputException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

public final class ArtistProposals {
    private ArtistProposals() {}

    public enum Bucket {
        NEW(Set.of(GoodsProposal.Status.SENT)),
        ACCEPTED(Set.of(GoodsProposal.Status.OPENED_AS_SURVEY, GoodsProposal.Status.OPENED_AS_PROJECT)),
        DECLINED(Set.of(GoodsProposal.Status.DECLINED));

        private final Set<GoodsProposal.Status> statuses;

        Bucket(Set<GoodsProposal.Status> statuses) { this.statuses = statuses; }

        public Set<GoodsProposal.Status> statuses() { return statuses; }

        public static Bucket parse(String value) {
            try {
                return valueOf(value);
            } catch (IllegalArgumentException exception) {
                throw new InvalidInputException("bucket: NEW, ACCEPTED, DECLINED 중 하나를 선택해 주세요.");
            }
        }
    }

    public enum Action { OPEN_SURVEY, PLAN, DECLINE }

    public record Inbox(List<Item> content, PageInfo pageInfo, Counts counts) {}
    public record Counts(@com.fasterxml.jackson.annotation.JsonProperty("new") long newCount, long accepted, long declined) {}

    public record Proposer(@Schema(example = "까치발") String nickname,
                           @Schema(example = "JP") String countryCode) {}

    @Schema(name = "ArtistGoodsProposalItem")
    @TranslationView(type="PROPOSAL",id="proposalId",fields={"message","referenceText"})
    public record Item(@Schema(example = "77") Long proposalId, GoodsProposal.Status status, Proposer proposer,
                       GoodsType goodsType, Long referencePostId, String referenceText, String message,
                       GoodsProposal.PriceRange priceRange, @Schema(example = "USD") String priceCurrency,
                       LocalDateTime createdAt, Long surveyId, Long projectId, String thumbnailUrl) {
        public static Item from(GoodsProposal proposal) {
            var post = proposal.getReferencePost();
            var proposer = new Proposer(proposal.getMember().getNickname(), proposal.getProposerCountryCode());
            return new Item(proposal.getId(), proposal.getStatus(), proposer, proposal.getGoodsType(),
                    post == null ? null : post.getId(), proposal.getReferenceText(), proposal.getMessage(),
                    proposal.getPriceRange(), proposal.getPriceCurrency(), proposal.getCreatedAt(),
                    proposal.getSurveyId(), proposal.getProjectId(), proposal.referenceImageUrl());
        }
    }

    @Schema(name = "ArtistGoodsProposalDetail")
    public record Detail(@com.fasterxml.jackson.annotation.JsonUnwrapped Item item, @Schema(example = "0") long version,
                         String referenceImageUrl, List<Action> allowedActions) {}

    @Schema(name = "GoodsProposalDeclineRequest")
    public record DeclineRequest(@Schema(description = "팬에게 공개하지 않는 선택 사유", example = "SCHEDULE")
                                 GoodsProposal.DeclineReason declineReason,
                                 @NotNull @PositiveOrZero @Schema(description = "굿즈 제안 상세에서 조회한 version 값", example = "0") Long expectedVersion) {}

    public record Declined(Long proposalId, GoodsProposal.Status status,
                           @Schema(description = "신규 반려에서는 null") String artistReply) {}
}
