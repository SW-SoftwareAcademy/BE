package com.jogakbo.domain.artist.service;

import com.jogakbo.domain.artist.dto.response.ArtistFollowNotificationResponse;
import com.jogakbo.domain.artist.dto.response.ArtistFollowResponse;
import com.jogakbo.domain.artist.dto.response.ArtistUnfollowResponse;
import com.jogakbo.domain.artist.dto.response.FollowNotification;
import com.jogakbo.domain.artist.dto.response.FollowedArtistResponse;
import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.entity.ArtistFollow;
import com.jogakbo.domain.artist.exception.ArtistErrorCode;
import com.jogakbo.domain.artist.repository.ArtistFollowRepository;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.global.common.PageResponse;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ArtistFollowService {
    private final ArtistRepository artists;
    private final ArtistFollowRepository follows;
    private final MemberAccess memberAccess;

    // 작가 행으로 변경 요청을 직렬화하고, 잠금을 얻은 뒤 커밋된 최신 팔로우를 읽습니다.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ArtistFollowResponse follow(Long memberId, long artistId) {
        memberAccess.findFan(memberId);
        Artist artist = lockArtist(artistId);
        ArtistFollow follow = follows.findByMemberIdAndArtistId(memberId, artistId)
                .orElseGet(() -> {
                    ArtistFollow created = follows.save(ArtistFollow.create(memberId, artistId));
                    artist.incrementFollowerCount();
                    return created;
                });
        return new ArtistFollowResponse(artistId, true, artist.getFollowerCount(), FollowNotification.from(follow));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ArtistUnfollowResponse unfollow(Long memberId, long artistId) {
        memberAccess.findFan(memberId);
        Artist artist = lockArtist(artistId);
        follows.findByMemberIdAndArtistId(memberId, artistId).ifPresent(follow -> {
            follows.delete(follow);
            artist.decrementFollowerCount();
        });
        return new ArtistUnfollowResponse(artistId, false, artist.getFollowerCount());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ArtistFollowNotificationResponse updateNotifications(Long memberId, long artistId,
                                                                Boolean newProject, Boolean productionUpdate) {
        memberAccess.findFan(memberId);
        lockArtist(artistId);
        ArtistFollow follow = follows.findByMemberIdAndArtistId(memberId, artistId)
                .orElseThrow(() -> new CustomException(ArtistErrorCode.FOLLOW_REQUIRED));
        follow.updateNotifications(newProject, productionUpdate);
        return ArtistFollowNotificationResponse.from(follow);
    }

    @Transactional(readOnly = true)
    public PageResponse<FollowedArtistResponse> listFollowings(Long memberId, Pageable pageable) {
        memberAccess.findFan(memberId);
        return PageResponse.from(follows.findPublicFollowings(memberId, pageable));
    }

    private Artist lockArtist(long artistId) {
        return artists.findLockedPublicById(artistId)
                .orElseThrow(() -> new CustomException(ArtistErrorCode.ARTIST_NOT_FOUND));
    }
}
