package com.jogakbo.domain.post.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.post.dto.response.PostLikeResponse;
import com.jogakbo.domain.post.exception.PostErrorCode;
import com.jogakbo.domain.post.repository.ArtistPostRepository;
import com.jogakbo.domain.project.entity.ProjectLike;
import com.jogakbo.domain.project.repository.ProjectLikeRepository;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PostLikeService {
    private final ArtistPostRepository posts;
    private final ProjectLikeRepository likes;
    private final MemberAccess access;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PostLikeResponse change(Long memberId, Long postId, boolean liked) {
        access.findUser(memberId);
        var post = posts.findLockedPublicById(postId)
                .orElseThrow(() -> new CustomException(PostErrorCode.POST_NOT_FOUND));
        var existing = likes.findByMemberIdAndTargetTypeAndTargetId(memberId, ProjectLike.POST_TARGET_TYPE, postId);
        if (liked && existing.isEmpty()) {
            likes.save(ProjectLike.forPost(memberId, postId));
            post.incrementLikeCount();
        }
        if (!liked && existing.isPresent()) {
            likes.delete(existing.get());
            post.decrementLikeCount();
        }
        return new PostLikeResponse(postId, liked, post.getLikeCount());
    }
}
