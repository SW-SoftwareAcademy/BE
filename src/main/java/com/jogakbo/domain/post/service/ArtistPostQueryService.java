package com.jogakbo.domain.post.service;

import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.exception.ArtistErrorCode;
import com.jogakbo.domain.artist.repository.ArtistFollowRepository;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.post.dto.response.PostFeed;
import com.jogakbo.domain.post.dto.response.PostView;
import com.jogakbo.domain.post.entity.ArtistPost;
import com.jogakbo.domain.post.exception.PostErrorCode;
import com.jogakbo.domain.post.repository.ArtistPostRepository;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectLike;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.repository.ProjectLikeRepository;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.domain.survey.entity.Survey;
import com.jogakbo.domain.survey.repository.SurveyRepository;
import com.jogakbo.domain.survey.repository.SurveyResponseRepository;
import com.jogakbo.domain.survey.repository.SurveyResponseRepository.SurveyTotal;
import com.jogakbo.global.common.PageInfo;
import com.jogakbo.global.common.PageResponse;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ArtistPostQueryService {
    private final ArtistPostRepository posts;
    private final ArtistRepository artists;
    private final ArtistFollowRepository follows;
    private final MemberRepository members;
    private final MemberAccess access;
    private final ProjectRepository projects;
    private final SurveyRepository surveys;
    private final ProjectLikeRepository likes;
    private final SurveyResponseRepository responses;
    private final ParticipationRepository participations;

    @Transactional
    public PageResponse<PostView> list(Long artistId, Long memberId, Pageable page) {
        artists.findPublicById(artistId).orElseThrow(() -> new CustomException(ArtistErrorCode.ARTIST_NOT_FOUND));
        Long viewer = fanId(memberId);
        var rows = posts.findAllByArtistIdOrderByCreatedAtDescIdDesc(artistId, page);
        var result = PageResponse.from(render(rows, viewer, false));
        if (viewer != null && page.getPageNumber() == 0 && rows.hasContent()) {
            LocalDateTime latest = rows.getContent().getFirst().getCreatedAt();
            LocalDateTime cutoff = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).plusSeconds(1);
            follows.markChecked(viewer, artistId, latest.isAfter(cutoff) ? cutoff : latest);
        }
        return result;
    }

    @Transactional(readOnly = true)
    public PostView detail(Long postId, Long memberId) {
        ArtistPost post = posts.findPublicById(postId).orElseThrow(() -> new CustomException(PostErrorCode.POST_NOT_FOUND));
        return render(List.of(post), fanId(memberId), true).apply(post);
    }

    @Transactional(readOnly = true)
    public PostFeed feed(Long memberId, Pageable page) {
        access.findFan(memberId);
        long followingCount = follows.countPublicFollowings(memberId);
        if (followingCount == 0) {
            return new PostFeed(0, new PostFeed.OpenItems(0, List.of()), List.of(), PageInfo.from(Page.empty(page)));
        }
        LocalDateTime now = LocalDateTime.now();
        // 기존 MySQL DATETIME의 초 단위 반올림으로 방금 올린 글이 빠지지 않게 합니다.
        LocalDateTime latest = now.truncatedTo(ChronoUnit.SECONDS).plusSeconds(1);
        var recent = render(posts.findFollowedRecentPosts(memberId, now.minusDays(7), latest, page), memberId, true);
        return new PostFeed(followingCount, openItems(memberId, now), recent.getContent(), PageInfo.from(recent));
    }

    private PostFeed.OpenItems openItems(Long memberId, LocalDateTime now) {
        var page = projects.findFollowedOpenFeed(memberId, now, PageRequest.of(0, 3));
        var projectIds = page.stream().filter(row -> !row.isSurvey()).map(ProjectRepository.FeedRow::getId).toList();
        var surveyIds = page.stream().filter(ProjectRepository.FeedRow::isSurvey).map(ProjectRepository.FeedRow::getId).toList();
        var openProjects = projectIds.isEmpty() ? Map.<Long, PostFeed.ProjectItem>of() : projectItems(memberId, projectIds);
        var openSurveys = surveyIds.isEmpty() ? Map.<Long, PostFeed.SurveyItem>of() : surveyItems(memberId, surveyIds);
        List<PostFeed.OpenItem> items = page.stream().<PostFeed.OpenItem>map(row ->
                row.isSurvey() ? openSurveys.get(row.getId()) : openProjects.get(row.getId()))
                .filter(Objects::nonNull).toList();
        return new PostFeed.OpenItems(page.getTotalElements(), items);
    }

    private Map<Long, PostFeed.ProjectItem> projectItems(Long memberId, List<Long> ids) {
        var mine = participations.findAllByMemberIdAndProjectIdInAndStatusInOrderByIdDesc(memberId, ids, ParticipationStatus.ACTIVE)
                .stream().collect(Collectors.toMap(ticket -> ticket.getProject().getId(), Function.identity(), (first, later) -> first));
        return projects.findAllByIdInAndStatusIn(ids, Set.of(ProjectStatus.RECRUITING)).stream()
                .collect(Collectors.toMap(Project::getId, project -> {
                    Participation ticket = mine.get(project.getId());
                    return new PostFeed.ProjectItem(PostView.LinkType.PROJECT, project.getId(), project.getTitle(),
                            project.getArtist().getArtistName(), thumbnail(project.getImageUrls()), project.getFundingEndAt().toLocalDate(),
                            project.getCurrentQuantity(), project.getGoalQuantity(),
                            ticket == null ? null : new PostFeed.MyParticipation(ticket.getId(), ticket.visibleBoardingNumber()));
                }));
    }

    private Map<Long, PostFeed.SurveyItem> surveyItems(Long memberId, List<Long> ids) {
        var mine = responses.findAllByMemberIdAndSurveyIdIn(memberId, ids).stream()
                .collect(Collectors.toMap(response -> response.getSurvey().getId(), response -> response.getQuantity()));
        var totals = responses.totalsBySurvey(ids).stream().collect(Collectors.toMap(SurveyTotal::getSurveyId, Function.identity()));
        return surveys.findAllByIdIn(ids).stream().collect(Collectors.toMap(Survey::getId, survey -> {
            SurveyTotal total = totals.get(survey.getId());
            return new PostFeed.SurveyItem(PostView.LinkType.SURVEY, survey.getId(), survey.getTitle(),
                    survey.getArtist().getArtistName(), thumbnail(survey.getImageUrls()), survey.getDeadline().toLocalDate(),
                    total == null ? 0 : total.getRespondentCount(), total == null ? 0 : total.getRequestedQuantity(),
                    mine.get(survey.getId()));
        }));
    }

    private Page<PostView> render(Page<ArtistPost> page, Long fanId, boolean includeArtist) {
        return page.map(render(page.getContent(), fanId, includeArtist));
    }

    private Function<ArtistPost, PostView> render(List<ArtistPost> rows, Long fanId, boolean includeArtist) {
        var surveyIds = rows.stream().map(ArtistPost::getLinkedSurveyId).filter(Objects::nonNull).distinct().toList();
        var projectIds = rows.stream().map(ArtistPost::getLinkedProjectId).filter(Objects::nonNull).distinct().toList();
        var artistIds = rows.stream().map(ArtistPost::getArtistId).distinct().toList();
        var linkedSurveys = surveyIds.isEmpty() ? Map.<Long, Survey>of() : surveys.findAllByIdIn(surveyIds).stream()
                .collect(Collectors.toMap(Survey::getId, Function.identity()));
        var linkedProjects = projectIds.isEmpty() ? Map.<Long, Project>of()
                : projects.findAllByIdInAndStatusIn(projectIds, ProjectStatus.VISIBLE_CONTENT).stream()
                .collect(Collectors.toMap(Project::getId, Function.identity()));
        var authors = !includeArtist || artistIds.isEmpty() ? Map.<Long, PostView.ArtistSummary>of()
                : artists.findAllById(artistIds).stream().collect(Collectors.toMap(Artist::getId,
                a -> new PostView.ArtistSummary(a.getId(), a.getArtistName(), a.getProfileImageUrl())));
        var liked = fanId == null || rows.isEmpty() ? Set.<Long>of() : likes.findLikedTargetIds(fanId,
                ProjectLike.POST_TARGET_TYPE, rows.stream().map(ArtistPost::getId).toList());
        return post -> new PostView(post.getId(), authors.get(post.getArtistId()), post.getCreatedAt(), post.getContent(),
                Objects.requireNonNullElse(post.getImageUrls(), List.of()),
                link(post, linkedSurveys, linkedProjects),
                post.getLikeCount(), 0, liked.contains(post.getId()));
    }

    private static PostView.Link link(ArtistPost post, Map<Long, Survey> surveys, Map<Long, Project> projects) {
        if ("SURVEY".equals(post.getLinkType()) && post.getLinkedSurveyId() != null) {
            Survey survey = surveys.get(post.getLinkedSurveyId());
            if (survey != null && survey.getArtist().getId().equals(post.getArtistId())) {
                return new PostView.Link(PostView.LinkType.SURVEY, survey.getId(), survey.getTitle(),
                        thumbnail(survey.getImageUrls()), survey.getDeadline().toLocalDate());
            }
        }
        if ("PROJECT".equals(post.getLinkType()) && post.getLinkedProjectId() != null) {
            Project project = projects.get(post.getLinkedProjectId());
            if (project != null && project.getArtist().getId().equals(post.getArtistId())) {
                return new PostView.Link(PostView.LinkType.PROJECT, project.getId(), project.getTitle(),
                        thumbnail(project.getImageUrls()), project.getFundingEndAt().toLocalDate());
            }
        }
        return null;
    }

    static String thumbnail(List<String> images) {
        return images.isEmpty() ? null : images.getFirst();
    }

    private Long fanId(Long memberId) {
        if (memberId == null) return null;
        return members.findById(memberId).filter(member -> member.getRole() == MemberRole.USER
                        && member.getMemberType() == MemberType.FAN && member.getStatus() == MemberStatus.ACTIVE)
                .map(member -> member.getId()).orElse(null);
    }
}
