package com.jogakbo.domain.artist.service;

import com.jogakbo.domain.artist.dto.request.ArtistSearchRequest;
import com.jogakbo.domain.artist.dto.response.ArtistListItem;
import com.jogakbo.domain.artist.dto.response.ArtistProfileResponse;
import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.entity.ArtistFollow;
import com.jogakbo.domain.artist.exception.ArtistErrorCode;
import com.jogakbo.domain.artist.repository.ArtistFollowRepository;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.global.common.PageResponse;
import com.jogakbo.global.exception.CustomException;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ArtistQueryService {
    private final ArtistRepository artists;
    private final ArtistFollowRepository follows;

    public PageResponse<ArtistListItem> list(Long memberId, ArtistSearchRequest request) {
        Specification<Artist> filters = publicArtists();
        if (!request.keyword().isEmpty()) {
            filters = filters.and(matchesKeyword(request.keyword()));
        }
        if (!request.genres().isEmpty()) {
            filters = filters.and(matchesGenres(request.genres()));
        }

        Sort newest = Sort.by(Sort.Direction.DESC, "createdAt", "id");
        Sort sort = request.sort() == ArtistSearchRequest.Sort.FOLLOWERS
                ? Sort.by(Sort.Direction.DESC, "followerCount").and(newest) : newest;
        Page<Artist> page = artists.findAll(filters, PageRequest.of(request.page(), request.size(), sort));
        Set<Long> following = followedArtistIds(memberId, page.getContent());
        return PageResponse.from(page.map(artist -> ArtistListItem.from(artist, following.contains(artist.getId()))));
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
                    builder.equal(member.get("memberType"), MemberType.ARTIST),
                    builder.equal(member.get("artistStatus"), ArtistStatus.APPROVED),
                    builder.equal(member.get("status"), MemberStatus.ACTIVE));
        };
    }

    private Specification<Artist> matchesKeyword(String keyword) {
        String escaped = keyword.toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_");
        String pattern = "%" + escaped + "%";
        return (root, query, builder) -> builder.or(
                builder.like(builder.lower(root.get("artistName")), pattern, '!'),
                builder.like(builder.lower(root.get("romanizedName")), pattern, '!'));
    }

    private Specification<Artist> matchesGenres(List<ArtistSearchRequest.Genre> genres) {
        return (root, query, builder) -> {
            Expression<String> storedGenres = builder.concat(",", builder.concat(root.get("genres"), ","));
            Predicate[] matches = genres.stream()
                    .map(genre -> builder.gt(builder.locate(storedGenres, "," + genre.name() + ","), 0))
                    .toArray(Predicate[]::new);
            return builder.or(matches);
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
