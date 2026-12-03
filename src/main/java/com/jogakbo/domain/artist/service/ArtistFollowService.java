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
import com.jogakbo.domain.artist.repository.ArtistDiscoveryRepository;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.global.common.PageResponse;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ArtistFollowService {
    private final ArtistRepository artists;
    private final ArtistFollowRepository follows;
    private final MemberAccess memberAccess;
    private final ArtistDiscoveryRepository discovery;

    // 작가 행으로 변경 요청을 직렬화하고, 잠금을 얻은 뒤 커밋된 최신 팔로우를 읽습니다.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ArtistFollowResponse follow(Long memberId, long artistId) {
        memberAccess.findUser(memberId);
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
        memberAccess.findUser(memberId);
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
        memberAccess.findUser(memberId);
        lockArtist(artistId);
        ArtistFollow follow = follows.findByMemberIdAndArtistId(memberId, artistId)
                .orElseThrow(() -> new CustomException(ArtistErrorCode.FOLLOW_REQUIRED));
        follow.updateNotifications(newProject, productionUpdate);
        return ArtistFollowNotificationResponse.from(follow);
    }

    @Transactional(readOnly = true)
    public PageResponse<FollowedArtistResponse> listFollowings(Long memberId, Pageable pageable) {
        memberAccess.findUser(memberId);
        LocalDateTime now = LocalDateTime.now();
        var page = discovery.followings(memberId, now, pageable);
        Map<Long, Artist> rows = artists.findAllById(page.getContent()).stream()
                .collect(Collectors.toMap(Artist::getId, Function.identity()));
        var own = page.isEmpty() ? Map.<Long, ArtistFollow>of()
                : follows.findAllByMemberIdAndArtistIdIn(memberId, page.getContent()).stream()
                .collect(Collectors.toMap(ArtistFollow::getArtistId, Function.identity()));
        var metrics = discovery.metrics(page.getContent(), now);
        return PageResponse.from(page.map(id -> {
            Artist artist = rows.get(id);
            ArtistFollow follow = own.get(id);
            var info = metrics.get(id);
            LocalDateTime checked = follow.getLastCheckedAt() == null ? follow.getCreatedAt() : follow.getLastCheckedAt();
            return new FollowedArtistResponse(id, artist.getArtistName(), artist.isVerified(), artist.getProfileImageUrl(),
                    info.activeProjectCount(), follow.isNotifyNewProject() || follow.isNotifyProductionUpdate(),
                    info.latestPostAt() != null && info.latestPostAt().isAfter(checked));
        }));
    }

    private Artist lockArtist(long artistId) {
        return artists.findLockedPublicById(artistId)
                .orElseThrow(() -> new CustomException(ArtistErrorCode.ARTIST_NOT_FOUND));
    }
}
