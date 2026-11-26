package com.jogakbo.domain.artist.service;

import com.jogakbo.domain.artist.dto.request.ArtistSearchRequest;
import com.jogakbo.domain.artist.dto.response.ArtistListItem;
import com.jogakbo.domain.artist.dto.response.ArtistProfileResponse;
import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.entity.ArtistFollow;
import com.jogakbo.domain.artist.exception.ArtistErrorCode;
import com.jogakbo.domain.artist.repository.ArtistFollowRepository;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.artist.repository.ArtistDiscoveryRepository;
import com.jogakbo.domain.artist.repository.ArtistRecommendationRepository;
import com.jogakbo.domain.post.entity.ArtistPost;
import com.jogakbo.domain.post.repository.ArtistPostRepository;
import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.global.common.PageResponse;
import com.jogakbo.global.exception.CustomException;
import jakarta.persistence.criteria.Join;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.time.LocalDateTime;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ArtistQueryService {
    private final ArtistRepository artists;
    private final ArtistFollowRepository follows;
    private final ArtistDiscoveryRepository discovery;
    private final ArtistPostRepository posts;
    private final ArtistRecommendationRepository recommendations;
    private final ArtistQueryTime time;

    public PageResponse<ArtistListItem> list(Long memberId, ArtistSearchRequest request) {
        var instant = time.now();
        LocalDateTime now = instant.toLocalDateTime();
        var context = request.sort() == ArtistSearchRequest.Sort.RECOMMENDED ? recommendations.context(memberId) : null;
        long seed = ArtistRecommendationPolicy.dailySeed(memberId,
                instant.withZoneSameInstant(java.time.ZoneId.of("Asia/Seoul")).toLocalDate());
        var page = discovery.search(request, now, PageRequest.of(request.page(), request.size()), context, seed);
        Map<Long, Artist> rows = artists.findAllById(page.getContent()).stream()
                .collect(Collectors.toMap(Artist::getId, Function.identity()));
        Set<Long> following = followedArtistIds(memberId, List.copyOf(rows.values()));
        var metrics = discovery.metrics(page.getContent(), now);
        var previewIds = discovery.previewPostIds(page.getContent(), now);
        Map<Long, ArtistPost> previews = previewIds.isEmpty() ? Map.of() : posts.findAllByIdIn(previewIds).stream()
                .collect(Collectors.toMap(ArtistPost::getId, Function.identity()));
        return PageResponse.from(page.map(id -> {
            List<String> images = previewIds.stream().map(previews::get).filter(Objects::nonNull)
                    .filter(post -> post.getArtistId().equals(id)).map(ArtistPost::getImageUrls)
                    .filter(Objects::nonNull).flatMap(List::stream).filter(Objects::nonNull).distinct().limit(3).toList();
            return ArtistListItem.from(rows.get(id), following.contains(id), metrics.get(id).activeProjectCount(), images);
        }));
    }

    public ArtistProfileResponse getProfile(Long memberId, long artistId) {
        Artist artist = artists.findOne(publicArtists().and((root, query, builder) ->
                        builder.equal(root.get("id"), artistId)))
                .orElseThrow(() -> new CustomException(ArtistErrorCode.ARTIST_NOT_FOUND));
        Optional<ArtistFollow> follow = memberId == null ? Optional.empty()
                : follows.findByMemberIdAndArtistId(memberId, artistId);
        return ArtistProfileResponse.from(artist, follow);
    }

    private Specification<Artist> publicArtists() {
        return (root, query, builder) -> {
            Join<Artist, Member> member = root.join("member");
            return builder.and(
                    builder.equal(member.get("role"), MemberRole.USER),
                    builder.equal(member.get("artistStatus"), ArtistStatus.APPROVED),
                    builder.equal(member.get("status"), MemberStatus.ACTIVE));
        };
    }

    private Set<Long> followedArtistIds(Long memberId, List<Artist> page) {
        if (memberId == null || page.isEmpty()) {
            return Set.of();
        }
        List<Long> artistIds = page.stream().map(Artist::getId).toList();
        return follows.findAllByMemberIdAndArtistIdIn(memberId, artistIds).stream()
                .map(ArtistFollow::getArtistId)
                .collect(Collectors.toSet());
    }
}
