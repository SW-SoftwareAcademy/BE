package com.jogakbo.domain.post.service;

import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.exception.ArtistErrorCode;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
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
import com.jogakbo.global.common.PageResponse;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    private final MemberRepository members;
    private final ProjectRepository projects;
    private final SurveyRepository surveys;
    private final ProjectLikeRepository likes;

    @Transactional(readOnly = true)
    public PageResponse<PostView> list(Long artistId, Long memberId, Pageable page) {
        artists.findPublicById(artistId).orElseThrow(() -> new CustomException(ArtistErrorCode.ARTIST_NOT_FOUND));
        return PageResponse.from(render(posts.findAllByArtistIdOrderByCreatedAtDescIdDesc(artistId, page), fanId(memberId), false));
    }

    @Transactional(readOnly = true)
    public PostView detail(Long postId, Long memberId) {
        ArtistPost post = posts.findPublicById(postId).orElseThrow(() -> new CustomException(PostErrorCode.POST_NOT_FOUND));
        return render(List.of(post), fanId(memberId), true).apply(post);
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
