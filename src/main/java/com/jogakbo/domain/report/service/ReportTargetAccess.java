package com.jogakbo.domain.report.service;

import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.post.entity.ArtistPost;
import com.jogakbo.domain.post.repository.ArtistPostRepository;
import com.jogakbo.domain.project.entity.*;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.domain.report.dto.response.ReportResponses;
import com.jogakbo.domain.report.entity.*;
import com.jogakbo.domain.report.exception.ReportErrorCode;
import com.jogakbo.domain.review.entity.Review;
import com.jogakbo.domain.review.repository.ReviewRepository;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.util.*;

@Component
@RequiredArgsConstructor
public class ReportTargetAccess {
    public static final Set<ProjectStatus> ONGOING = EnumSet.of(ProjectStatus.RECRUITING, ProjectStatus.PAYMENT, ProjectStatus.PRODUCTION);
    private final ArtistRepository artists;
    private final ProjectRepository projects;
    private final ArtistPostRepository posts;
    private final ReviewRepository reviews;
    private final MemberRepository members;
    private final EntityManager em;

    public View read(ReportTargetType type, Long id) {
        if (id == null || id <= 0) throw new InvalidInputException("targetId: 양수 ID가 필요합니다.");
        return switch (type) {
            case PROJECT -> {
                Project p = projects.findById(id).orElseThrow(ReportTargetAccess::notFound);
                yield new View(type, id, p.getArtist(), p, null, null);
            }
            case ARTIST -> new View(type, id, artists.findById(id).orElseThrow(ReportTargetAccess::notFound), null, null, null);
            case POST -> {
                ArtistPost p = posts.findById(id).orElseThrow(ReportTargetAccess::notFound);
                yield new View(type, id, artists.findById(p.getArtistId()).orElseThrow(ReportTargetAccess::notFound), null, p, null);
            }
            case REVIEW -> {
                Review r = reviews.findById(id).orElseThrow(ReportTargetAccess::notFound);
                yield new View(type, id, r.getParticipation().getProject().getArtist(), r.getParticipation().getProject(), null, r);
            }
        };
    }

    // Same ordering as artist studio writes: owner member -> artist -> projects in ID order.
    // It also serializes first report-target creation without a unique-key exception poisoning the transaction.
    public View lock(ReportTargetType type, Long id) {
        View initial = read(type, id);
        members.findLockedById(initial.artist().getMember().getId()).orElseThrow(ReportTargetAccess::notFound);
        em.refresh(initial.artist().getMember());
        em.refresh(initial.artist(), LockModeType.PESSIMISTIC_WRITE);
        if (initial.project() != null) em.refresh(initial.project());
        if (initial.post() != null) em.refresh(initial.post(), LockModeType.PESSIMISTIC_WRITE);
        if (initial.review() != null) em.refresh(initial.review(), LockModeType.PESSIMISTIC_WRITE);
        return initial;
    }

    public List<ReportAction> allowed(View v) {
        var result = new ArrayList<ReportAction>();
        result.add(ReportAction.NO_ISSUE);
        if (v.type() == ReportTargetType.PROJECT || v.type() == ReportTargetType.ARTIST) {
            if (v.artist().isVerified()) result.add(ReportAction.WARN_ARTIST);
            if (v.type() == ReportTargetType.ARTIST && v.artist().isVerified()) result.add(ReportAction.REVOKE_VERIFICATION);
            if (v.type() == ReportTargetType.PROJECT && ONGOING.contains(v.project().getStatus())) result.add(ReportAction.TAKE_DOWN_PROJECT);
        } else if (!v.hidden()) result.add(ReportAction.HIDE_CONTENT);
        return List.copyOf(result);
    }

    public ReportResponses.Target target(View v) {
        Long projectId = v.project() == null ? null : v.project().getId();
        Long participants = v.type() == ReportTargetType.PROJECT
                ? em.createQuery("select count(distinct p.memberId) from Participation p where p.project.id = :id and p.type = BOARDING "
                        + "and p.status not in (CANCELLED, EXPIRED, RECRUIT_FAILED, WAITING_ENDED)", Long.class)
                    .setParameter("id", projectId).getSingleResult() : null;
        String author = v.review() == null ? v.artist().getArtistName()
                : members.findById(v.review().getParticipation().getMemberId()).map(m -> m.getNickname()).orElse("탈퇴한 회원");
        return new ReportResponses.Target(v.type(), v.id(), v.title(), v.project() == null ? null : v.project().getStatus().name(),
                participants, projectId, author, v.post() != null ? v.post().getContent() : v.review() != null ? v.review().getContent() : null,
                v.hidden() ? "HIDDEN" : "VISIBLE");
    }

    public record View(ReportTargetType type, Long id, Artist artist, Project project, ArtistPost post, Review review) {
        public String title() {
            return switch (type) {
                case PROJECT -> project.getTitle();
                case ARTIST -> artist.getArtistName();
                case POST -> artist.getArtistName() + "의 게시물";
                case REVIEW -> "탑승 후기 · " + project.getTitle();
            };
        }
        public boolean hidden() { return post != null ? post.isHidden() : review != null && review.isHidden(); }
        public String thumbnail() {
            if (post != null && post.getImageUrls() != null && !post.getImageUrls().isEmpty()) return post.getImageUrls().getFirst();
            return project != null && !project.getImageUrls().isEmpty() ? project.getImageUrls().getFirst() : artist.getProfileImageUrl();
        }
    }

    public static CustomException notFound() { return new CustomException(ReportErrorCode.TARGET_NOT_FOUND); }
}
