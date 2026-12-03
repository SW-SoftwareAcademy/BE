package com.jogakbo.domain.proposal.service;

import com.jogakbo.domain.artist.exception.ArtistErrorCode;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.post.entity.ArtistPost;
import com.jogakbo.domain.post.exception.PostErrorCode;
import com.jogakbo.domain.post.repository.ArtistPostRepository;
import com.jogakbo.domain.project.service.ProjectStudioAccess;
import com.jogakbo.domain.proposal.dto.ArtistProposals;
import com.jogakbo.domain.proposal.dto.ProposalResponses;
import com.jogakbo.domain.proposal.entity.GoodsProposal;
import com.jogakbo.domain.proposal.exception.ProposalErrorCode;
import com.jogakbo.domain.proposal.repository.GoodsProposalRepository;
import com.jogakbo.global.common.PageInfo;
import com.jogakbo.global.common.PageResponse;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class GoodsProposalService {
    private final MemberAccess members;
    private final ArtistRepository artists;
    private final ArtistPostRepository posts;
    private final GoodsProposalRepository proposals;
    private final ProjectStudioAccess studioAccess;
    private final ProposalResultNotifications notifications;

    @Transactional
    public ProposalResponses.Created submit(Long memberId, Long artistId, ProposalResponses.Request request) {
        var member = members.findUser(memberId);
        var artist = artists.findPublicById(artistId)
                .orElseThrow(() -> new CustomException(ArtistErrorCode.ARTIST_NOT_FOUND));
        String referenceText = request.referenceText() == null || request.referenceText().isBlank()
                ? null : request.referenceText().strip();
        ArtistPost reference = null;
        if (request.referencePostId() != null) {
            if (referenceText != null) throw new InvalidInputException("작품 게시물과 직접 입력 중 하나만 보내 주세요.");
            reference = posts.findByIdAndArtistId(request.referencePostId(), artistId)
                    .orElseThrow(() -> new CustomException(PostErrorCode.POST_NOT_FOUND));
        }
        var proposal = proposals.save(new GoodsProposal(member, artist, request.goodsType(), reference, referenceText,
                request.message().strip(), request.priceRange()));
        return new ProposalResponses.Created(proposal.getId(), artistId, proposal.getStatus(), proposal.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public PageResponse<ProposalResponses.MyProposal> sentByFan(Long memberId, Pageable page) {
        members.findUser(memberId);
        return PageResponse.from(proposals.findAllByMemberIdOrderByCreatedAtDescIdDesc(memberId, page).map(proposal ->
                new ProposalResponses.MyProposal(proposal.getId(), new ProposalResponses.ArtistSummary(
                        proposal.getArtist().getId(), proposal.getArtist().getArtistName()), proposal.getGoodsType(),
                        proposal.getMessage(), proposal.getCreatedAt(), proposal.getStatus(), proposal.getSurveyId(),
                        proposal.getProjectId(), null)));
    }

    @Transactional(readOnly = true)
    public ArtistProposals.Inbox inbox(Long memberId, ArtistProposals.Bucket bucket, Pageable page) {
        Long artistId = studioAccess.artist(memberId, false).getId();
        var items = proposals.findAllByArtistIdAndStatusInOrderByCreatedAtDescIdDesc(artistId, bucket.statuses(), page);
        var counts = proposals.countByArtistStatus(artistId).stream().collect(Collectors.toMap(
                GoodsProposalRepository.StatusCount::getStatus, GoodsProposalRepository.StatusCount::getTotal));
        return new ArtistProposals.Inbox(items.map(ArtistProposals.Item::from).getContent(), PageInfo.from(items),
                new ArtistProposals.Counts(counts.getOrDefault(GoodsProposal.Status.SENT, 0L),
                        counts.getOrDefault(GoodsProposal.Status.OPENED_AS_SURVEY, 0L)
                                + counts.getOrDefault(GoodsProposal.Status.OPENED_AS_PROJECT, 0L),
                        counts.getOrDefault(GoodsProposal.Status.DECLINED, 0L)));
    }

    @Transactional(readOnly = true)
    public ArtistProposals.Detail received(Long memberId, Long proposalId) {
        Long artistId = studioAccess.artist(memberId, false).getId();
        var proposal = proposals.findByIdAndArtistId(proposalId, artistId)
                .orElseThrow(() -> new CustomException(ProposalErrorCode.NOT_FOUND));
        var item = ArtistProposals.Item.from(proposal);
        var actions = proposal.getStatus() == GoodsProposal.Status.SENT ? List.of(ArtistProposals.Action.values())
                : List.<ArtistProposals.Action>of();
        return new ArtistProposals.Detail(item, proposal.getVersion(), item.thumbnailUrl(), actions);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ArtistProposals.Declined decline(Long memberId, Long proposalId, ArtistProposals.DeclineRequest request) {
        Long artistId = studioAccess.artist(memberId, true).getId();
        var proposal = proposals.findLockedByIdAndArtistId(proposalId, artistId)
                .orElseThrow(() -> new CustomException(ProposalErrorCode.NOT_FOUND));
        if (proposal.getStatus() == GoodsProposal.Status.DECLINED && proposal.getVersion() - 1 == request.expectedVersion()
                && proposal.getDeclineReason() == request.declineReason()) {
            return new ArtistProposals.Declined(proposalId, GoodsProposal.Status.DECLINED, null);
        }
        if (proposal.getStatus() != GoodsProposal.Status.SENT || proposal.getVersion() != request.expectedVersion()) {
            throw new CustomException(ProposalErrorCode.CONFLICT);
        }
        proposal.decline(request.declineReason(), LocalDateTime.now());
        notifications.publish(proposal);
        return new ArtistProposals.Declined(proposalId, GoodsProposal.Status.DECLINED, null);
    }
}
