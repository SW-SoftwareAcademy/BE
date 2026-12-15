package com.jogakbo.domain.review.service;

import com.jogakbo.domain.artist.exception.ArtistErrorCode;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.file.service.ProfileFileService;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.project.entity.ProjectLike;
import com.jogakbo.domain.project.repository.ProjectLikeRepository;
import com.jogakbo.domain.review.dto.response.ReviewPage;
import com.jogakbo.domain.review.repository.ReviewRepository;
import com.jogakbo.global.common.PageInfo;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ReviewQueryService {
    private final ReviewRepository reviews;
    private final ArtistRepository artists;
    private final MemberRepository members;
    private final ProjectLikeRepository likes;
    private final ProfileFileService files;

    @Transactional(readOnly = true)
    public ReviewPage list(Long artistId, Long memberId, Pageable pageable) {
        return list(artistId, null, memberId, pageable);
    }

    @Transactional(readOnly = true)
    public ReviewPage list(Long artistId, Long projectId, Long memberId, Pageable pageable) {
        if (projectId != null && projectId <= 0) throw new com.jogakbo.global.exception.InvalidInputException("projectId: 양의 정수가 필요합니다.");
        artists.findPublicById(artistId).orElseThrow(() -> new CustomException(ArtistErrorCode.ARTIST_NOT_FOUND));
        var counts = reviews.ratingCounts(artistId, projectId);
        long total = counts.stream().mapToLong(ReviewRepository.RatingCount::getTotal).sum();
        var summary = new ReviewPage.Summary(total, rating(counts, ReviewRepository.RatingCount::getGoods, total),
                rating(counts, ReviewRepository.RatingCount::getSchedule, total),
                rating(counts, ReviewRepository.RatingCount::getCommunication, total));
        var page = reviews.findPublicPage(artistId, projectId, pageable);
        if (page.isEmpty()) return new ReviewPage(summary, List.of(), PageInfo.from(page));

        var authorIds = page.stream().map(r -> r.getParticipation().getMemberId()).distinct().toList();
        var authors = members.findAllById(authorIds).stream().collect(Collectors.toMap(m -> m.getId(), Function.identity()));
        var reviewCounts = memberCounts(reviews.reviewCounts(authorIds));
        var boardingCounts = memberCounts(reviews.participationCounts(authorIds));
        var reviewers = new HashMap<Long, ReviewPage.Reviewer>();
        authors.forEach((id, author) -> reviewers.put(id, new ReviewPage.Reviewer(author.getNickname(),
                author.getProfileImageKey() == null ? null : files.findImageUrl(author.getProfileImageKey()).orElse(null),
                boardingCounts.getOrDefault(id, 0L), reviewCounts.getOrDefault(id, 0L))));
        Long fanId = memberId == null ? null : members.findById(memberId)
                .filter(m -> m.getRole() == MemberRole.USER && m.getStatus() == MemberStatus.ACTIVE)
                .map(m -> m.getId()).orElse(null);
        var helpful = fanId == null ? Set.<Long>of() : likes.findLikedTargetIds(fanId, ProjectLike.REVIEW_TARGET_TYPE,
                page.stream().map(r -> r.getId()).toList());
        var items = page.stream().map(r -> {
            var project = r.getParticipation().getProject();
            var images = project.getImageUrls();
            return new ReviewPage.Item(r.getId(), reviewers.get(r.getParticipation().getMemberId()),
                    new ReviewPage.Ratings(r.getGoodsRating(), r.getScheduleRating(), r.getCommunicationRating()), r.getContent(),
                    new ReviewPage.Project(project.getId(), project.getTitle(), images == null || images.isEmpty() ? null : images.getFirst(),
                            project.getArtist().getArtistName()), r.getCreatedAt(), r.getHelpfulCount(), helpful.contains(r.getId()),r.getImageUrls(),
                    fanId != null && fanId.equals(r.getParticipation().getMemberId()));
        }).toList();
        return new ReviewPage(summary, items, PageInfo.from(page));
    }

    private static Map<Long, Long> memberCounts(List<ReviewRepository.MemberCount> rows) {
        return rows.stream().collect(Collectors.toMap(ReviewRepository.MemberCount::getMemberId, ReviewRepository.MemberCount::getTotal));
    }

    private static ReviewPage.RatingSummary rating(List<ReviewRepository.RatingCount> rows,
                                                   Function<ReviewRepository.RatingCount, String> label, long total) {
        Map<String, Long> counts = new TreeMap<>();
        rows.forEach(row -> counts.merge(label.apply(row), row.getTotal(), Long::sum));
        var sorted = counts.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()
                .thenComparing(Map.Entry.comparingByKey())).toList();
        var distribution = sorted.stream().map(e -> new ReviewPage.Distribution(e.getKey(), (int) Math.round(e.getValue() * 100.0 / total))).toList();
        return distribution.isEmpty() ? new ReviewPage.RatingSummary(null, 0, List.of())
                : new ReviewPage.RatingSummary(distribution.getFirst().label(), distribution.getFirst().ratio(), distribution);
    }
}
