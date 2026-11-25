package com.jogakbo.domain.report.service;

import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.member.entity.*;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.service.NotificationPublisher;
import com.jogakbo.domain.project.entity.*;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.domain.report.entity.*;
import com.jogakbo.domain.report.repository.ModerationRefundWorkRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.*;
import java.util.function.Function;

@Service
@RequiredArgsConstructor
public class ModerationService {
    private final ProjectRepository projects;
    private final ModerationRefundWorkRepository refunds;
    private final MemberRepository members;
    private final NotificationPublisher notifications;
    private final EntityManager em;

    public Effect apply(ReportTargetAccess.View view, ReportAction action, Long actorId, String reason) {
        List<Long> takenDown = new ArrayList<>();
        Map<String, String> previousProjectStates = new LinkedHashMap<>();
        int participants = 0;
        int artistNotifications = 0;
        if (action == ReportAction.HIDE_CONTENT) {
            if (view.post() != null) view.post().hide();
            else view.review().hide();
        }
        if (action == ReportAction.WARN_ARTIST) view.artist().warn();
        if (action == ReportAction.REVOKE_VERIFICATION
                || (action == ReportAction.WARN_ARTIST && view.artist().getWarningCount() >= 3)) {
            Artist artist = view.artist();
            artist.revokeVerification();
            artist.getMember().updateArtistStatus(ArtistStatus.REVOKED);
            for (Long id : projects.findModerationCandidates(artist.getId(), ReportTargetAccess.ONGOING)) {
                Project project = projects.findLockedByIdAndArtistId(id, artist.getId()).orElseThrow(ReportTargetAccess::notFound);
                em.refresh(project, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
                // A lifecycle/payment operation can finish while we wait for its project lock.
                if (ReportTargetAccess.ONGOING.contains(project.getStatus())) {
                    previousProjectStates.put(id.toString(), project.getStatus().name());
                    participants += takeDown(project, actorId, reason);
                    takenDown.add(id);
                }
            }
        } else if (action == ReportAction.TAKE_DOWN_PROJECT) {
            Project project = projects.findLockedByIdAndArtistId(view.id(), view.artist().getId()).orElseThrow(ReportTargetAccess::notFound);
            em.refresh(project, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
            if (!ReportTargetAccess.ONGOING.contains(project.getStatus())) throw ReportService.conflict();
            previousProjectStates.put(project.getId().toString(), project.getStatus().name());
            participants += takeDown(project, actorId, reason);
            takenDown.add(project.getId());
        }
        if (action != ReportAction.NO_ISSUE && action != ReportAction.HIDE_CONTENT) {
            artistNotifications = notify(view.artist().getMember().getId(), Notification.TargetType.ARTIST,
                    view.artist().getId(), lang -> ModerationMessages.artist(!view.artist().isVerified(), reason, lang));
        }
        return new Effect(List.copyOf(takenDown), Map.copyOf(previousProjectStates), participants, artistNotifications);
    }

    /** 관리자 직접 내림(B14). 신고 처리의 내림과 같은 탑승자 알림·POLICY_PENDING 환불 작업을 남기고 작가에게 사유를 알린다. */
    public Effect takeDownDirectly(Project lockedProject, Long actorId, String reason) {
        String previous = lockedProject.getStatus().name();
        int participants = takeDown(lockedProject, actorId, reason);
        int artistNotifications = notify(lockedProject.getArtist().getMember().getId(), Notification.TargetType.PROJECT,
                lockedProject.getId(), lang -> ModerationMessages.artistProjectTakenDown(reason, lang));
        return new Effect(List.of(lockedProject.getId()), Map.of(lockedProject.getId().toString(), previous),
                participants, artistNotifications);
    }

    private int takeDown(Project project, Long actorId, String reason) {
        project.takeDown();
        if (!refunds.existsByProjectId(project.getId())) refunds.save(new ModerationRefundWork(project.getId(), actorId, reason));
        List<Long> recipients = em.createQuery("select distinct p.memberId from Participation p where p.project.id = :id "
                        + "and p.status not in (CANCELLED, EXPIRED, RECRUIT_FAILED, WAITING_ENDED)", Long.class)
                .setParameter("id", project.getId()).getResultList();
        int count = 0;
        for (Long memberId : recipients) {
            count += notify(memberId, Notification.TargetType.PROJECT, project.getId(), ModerationMessages::project);
        }
        return count;
    }

    public int reporterResult(Report report, ReportAction action) {
        // A result notice never includes another reporter, their text, or internal warning history.
        Notification.TargetType type = report.getTarget().getTargetType() == ReportTargetType.PROJECT
                ? Notification.TargetType.PROJECT : Notification.TargetType.ARTIST;
        Long targetId = type == Notification.TargetType.PROJECT ? report.getTarget().getTargetId() : report.getTarget().getArtistId();
        return notify(report.getReporterId(), type, targetId, lang -> ModerationMessages.result(action, lang));
    }

    private int notify(Long memberId, Notification.TargetType type, Long targetId, Function<String, NotificationPublisher.Text> render) {
        var member = members.findById(memberId);
        if (member.isEmpty() || member.get().getStatus() != MemberStatus.ACTIVE || member.get().getRole() != MemberRole.USER) return 0;
        notifications.publish(memberId, new NotificationPublisher.Notice(Notification.Type.REPORT_RESULT, type, targetId,
                NotificationPublisher.PushPreference.GENERAL, null), render);
        return 1;
    }

    public record Effect(List<Long> takenDownProjectIds, Map<String, String> previousProjectStates,
                         int participantNotifications, int artistNotifications) {}
}
