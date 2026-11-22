package com.jogakbo.domain.proposal.service;

import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.domain.proposal.entity.GoodsProposal;
import com.jogakbo.domain.proposal.repository.GoodsProposalRepository;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
public class ProposalPublication {
    private final GoodsProposalRepository proposals;
    private final ProposalResultNotifications notifications;

    public GoodsProposal lockSent(Long proposalId, Long artistId) {
        if (proposalId == null) return null;
        return proposals.findLockedByIdAndArtistId(proposalId, artistId)
                .filter(proposal -> proposal.getStatus() == GoodsProposal.Status.SENT)
                .orElseThrow(ProposalPublication::sourceUnavailable);
    }

    public GoodsProposal lockForProject(Long proposalId, Long surveyId, Long artistId) {
        if (surveyId == null) return lockSent(proposalId, artistId);
        var linked = proposals.findLockedBySurveyIdAndArtistId(surveyId, artistId).orElse(null);
        if (linked == null && proposalId == null) return null;
        if (linked == null || linked.getStatus() != GoodsProposal.Status.OPENED_AS_SURVEY
                || (proposalId != null && !proposalId.equals(linked.getId()))) {
            throw sourceUnavailable();
        }
        return linked;
    }

    public void openedSurvey(GoodsProposal proposal, Long surveyId, LocalDateTime now) {
        if (proposal != null) {
            proposal.openAsSurvey(surveyId, now);
            notifications.publish(proposal);
        }
    }

    public Long openedProject(GoodsProposal proposal, Long projectId, LocalDateTime now) {
        if (proposal == null) return null;
        proposal.openAsProject(projectId, now);
        return notifications.publish(proposal);
    }

    private static CustomException sourceUnavailable() {
        return new CustomException(ProjectErrorCode.SOURCE_UNAVAILABLE);
    }
}
