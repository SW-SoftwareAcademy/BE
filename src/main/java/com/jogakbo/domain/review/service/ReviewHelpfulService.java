package com.jogakbo.domain.review.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.project.entity.ProjectLike;
import com.jogakbo.domain.project.repository.ProjectLikeRepository;
import com.jogakbo.domain.review.dto.response.ReviewHelpfulResponse;
import com.jogakbo.domain.review.exception.ReviewErrorCode;
import com.jogakbo.domain.review.repository.ReviewRepository;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReviewHelpfulService {
    private final MemberAccess access;
    private final ReviewRepository reviews;
    private final ProjectLikeRepository likes;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReviewHelpfulResponse change(Long memberId, Long reviewId, boolean helpful) {
        access.findUser(memberId);
        var review = reviews.findLockedPublicById(reviewId)
                .orElseThrow(() -> new CustomException(ReviewErrorCode.REVIEW_NOT_FOUND));
        if (helpful && review.getParticipation().getMemberId().equals(memberId)) {
            throw new CustomException(ReviewErrorCode.OWN_REVIEW);
        }
        var existing = likes.findByMemberIdAndTargetTypeAndTargetId(memberId, ProjectLike.REVIEW_TARGET_TYPE, reviewId);
        if (helpful && existing.isEmpty()) {
            likes.save(ProjectLike.forReview(memberId, reviewId));
            review.incrementHelpfulCount();
        } else if (!helpful && existing.isPresent()) {
            likes.delete(existing.get());
            review.decrementHelpfulCount();
        }
        return new ReviewHelpfulResponse(reviewId, helpful, review.getHelpfulCount());
    }
}
