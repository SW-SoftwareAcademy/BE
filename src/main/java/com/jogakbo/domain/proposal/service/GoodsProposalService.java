package com.jogakbo.domain.proposal.service;

import com.jogakbo.domain.artist.exception.ArtistErrorCode;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.post.entity.ArtistPost;
import com.jogakbo.domain.post.repository.ArtistPostRepository;
import com.jogakbo.domain.proposal.dto.ProposalResponses;
import com.jogakbo.domain.proposal.entity.GoodsProposal;
import com.jogakbo.domain.proposal.exception.ProposalErrorCode;
import com.jogakbo.domain.proposal.repository.GoodsProposalRepository;
import com.jogakbo.global.common.PageResponse;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GoodsProposalService {
    private final MemberAccess members;
    private final ArtistRepository artists;
    private final ArtistPostRepository posts;
    private final GoodsProposalRepository proposals;

    @Transactional
    public ProposalResponses.Created submit(Long memberId, Long artistId, ProposalResponses.Request request) {
        var member = members.findFan(memberId);
        var artist = artists.findPublicById(artistId)
                .orElseThrow(() -> new CustomException(ArtistErrorCode.ARTIST_NOT_FOUND));
        String referenceText = request.referenceText() == null || request.referenceText().isBlank()
                ? null : request.referenceText().strip();
        ArtistPost reference = null;
        if (request.referencePostId() != null) {
            if (referenceText != null) throw new InvalidInputException("작품 게시물과 직접 입력 중 하나만 보내 주세요.");
            reference = posts.findByIdAndArtistId(request.referencePostId(), artistId)
                    .orElseThrow(() -> new CustomException(ProposalErrorCode.REFERENCE_POST_NOT_FOUND));
        }
        var proposal = proposals.save(new GoodsProposal(member, artist, request.goodsType(), reference, referenceText,
                request.message().strip(), request.priceRange()));
        return new ProposalResponses.Created(proposal.getId(), artistId, proposal.getStatus(), proposal.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public PageResponse<ProposalResponses.MyProposal> sentByFan(Long memberId, Pageable page) {
        members.findFan(memberId);
        return PageResponse.from(proposals.findAllByMemberIdOrderByCreatedAtDescIdDesc(memberId, page).map(proposal ->
                new ProposalResponses.MyProposal(proposal.getId(), new ProposalResponses.ArtistSummary(
                        proposal.getArtist().getId(), proposal.getArtist().getArtistName()), proposal.getGoodsType(),
                        proposal.getMessage(), proposal.getCreatedAt(), proposal.getStatus(), proposal.getSurveyId(),
                        proposal.getProjectId(), null)));
    }
}
