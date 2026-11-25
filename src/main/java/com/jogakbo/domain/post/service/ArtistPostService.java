package com.jogakbo.domain.post.service;

import com.jogakbo.domain.file.service.ProfileFileService;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.service.NotificationPublisher;
import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.post.dto.request.PostCreateRequest;
import com.jogakbo.domain.post.entity.ArtistPost;
import com.jogakbo.domain.post.repository.ArtistPostRepository;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.domain.project.service.ProjectStudioAccess;
import com.jogakbo.domain.project.service.ProjectStudioLifecycle;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ArtistPostService {
    private final ProjectStudioAccess access;
    private final ProjectStudioLifecycle lifecycle;
    private final ArtistPostRepository posts;
    private final ProfileFileService files;
    private final ParticipationRepository tickets;
    private final MemberRepository members;
    private final NotificationPublisher notifications;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Created create(Long memberId, PostCreateRequest request) {
        Long artistId = access.artist(memberId, true).getId();
        var ids = request.imageFileIds() == null ? List.<Long>of() : request.imageFileIds();
        if (new HashSet<>(ids).size() != ids.size()) throw new InvalidInputException("imageFileIds: 사진을 중복 선택할 수 없습니다.");
        boolean sample = request.productionMilestone() != null;
        boolean linked = request.linkType() != null;
        if (linked != (request.linkedProjectId() != null) || (!linked && (request.notifyParticipants() || sample))) {
            throw new InvalidInputException("linkedProjectId: 공동제작 연결을 확인해 주세요.");
        }
        if (sample && ids.isEmpty()) throw new InvalidInputException("imageFileIds: 샘플 사진을 첨부해 주세요.");
        var images = ids.stream().map(id -> files.findOwnedArtistImageUrl(memberId, id, "POST_IMAGE")).toList();
        Project project = linked ? access.lockOwned(request.linkedProjectId(), artistId) : null;
        if (project != null && project.getStatus() == ProjectStatus.TAKEN_DOWN) throw conflict();
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        if (sample) {
            if (project.getStatus() != ProjectStatus.PRODUCTION || project.getSampleCompletedAt() != null) throw conflict();
            project.completeSample(now);
        } else if (project != null && project.isReadyForProduction() && request.notifyParticipants()) {
            lifecycle.startProductionLocked(project, now);
        }
        var post = posts.save(new ArtistPost(artistId, request.content().strip(), request.linkedProjectId(), images));
        long recipients = request.notifyParticipants() || sample ? notifyParticipants(project, sample) : 0;
        return new Created(post.getId(), post.getCreatedAt(), recipients);
    }

    private long notifyParticipants(Project project, boolean sample) {
        var eligible = EnumSet.copyOf(ParticipationStatus.ACTIVE);
        eligible.remove(ParticipationStatus.WAITING);
        var participants = project.getStatus() == ProjectStatus.PRODUCTION || project.getStatus() == ProjectStatus.SHIPPED
                ? tickets.findPaidShipmentTickets(project.getId())
                : tickets.findByProjectIdAndStatusIn(project.getId(), eligible);
        List<Long> recipients = participants.stream()
                .map(Participation::getMemberId).distinct().toList();
        var active = members.findAllById(recipients).stream()
                .filter(member -> member.getRole() == MemberRole.USER && member.getStatus() == MemberStatus.ACTIVE).toList();
        var notice = new NotificationPublisher.Notice(Notification.Type.ARTIST_UPDATE, Notification.TargetType.PROJECT,
                project.getId(), NotificationPublisher.PushPreference.PARTICIPANT_UPDATE, null);
        active.forEach(member -> notifications.publish(member.getId(), notice,
                language -> new NotificationPublisher.Text(switch (language) {
                    case "en" -> sample ? "The sample is ready" : "New project update";
                    case "ja" -> sample ? "サンプルが完成しました" : "共同制作の新しいお知らせ";
                    case "fil" -> sample ? "Handa na ang sample" : "Bagong balita sa proyekto";
                    default -> sample ? "샘플이 완성됐어요" : "공동제작 소식이 올라왔어요";
                }, project.getTitle())));
        return active.size();
    }

    private static CustomException conflict() {
        return new CustomException(ProjectErrorCode.STUDIO_CONFLICT);
    }

    public record Created(@Schema(example = "501") Long postId,
                          @Schema(example = "2027-01-08T12:30:00") LocalDateTime createdAt,
                          @Schema(example = "13") long notifiedCount) {}
}
