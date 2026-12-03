package com.jogakbo.domain.proposal.dto;

import com.jogakbo.domain.translation.dto.TranslationView;
import com.jogakbo.domain.project.dto.request.ProjectRegistration.GoodsType;
import com.jogakbo.domain.proposal.entity.GoodsProposal;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public final class ProposalResponses {
    private ProposalResponses() {}

    @Schema(name = "GoodsProposalRequest")
    public record Request(@NotNull @Schema(description = "제안하려는 굿즈 종류", example = "KEYRING") GoodsType goodsType,
                          @Positive @Schema(description = "선택한 해당 작가의 작품 게시물 ID", example = "498") Long referencePostId,
                          @Size(max = 100) @Schema(description = "작품 직접 입력 텍스트", example = "단청 호랑이") String referenceText,
                          @NotBlank @Size(max = 200) @Schema(description = "작가에게 전달할 제안 내용", example = "단청 호랑이 버전을 키링으로 갖고 싶어요.") String message,
                          @Schema(description = "선택한 USD 가격 구간. UNDER_5, FROM_5_TO_15, OVER_15", example = "FROM_5_TO_15")
                          GoodsProposal.PriceRange priceRange) {}

    @Schema(name = "GoodsProposalCreated")
    public record Created(@Schema(example = "77") Long proposalId, @Schema(example = "3") Long artistId,
                          @Schema(example = "SENT") GoodsProposal.Status status,
                          @Schema(example = "2026-11-20T11:30:00") LocalDateTime createdAt) {}

    @TranslationView(type="PROPOSAL",id="proposalId",fields={"message"})
    public record MyProposal(Long proposalId, ArtistSummary artist, GoodsType goodsType, String message,
                             LocalDateTime createdAt, GoodsProposal.Status status, Long surveyId, Long projectId,
                             @Schema(description = "공개 작가 답변. 내부 반려 사유는 반환하지 않습니다.") String artistReply) {}

    public record ArtistSummary(Long artistId, String name) {}
}
