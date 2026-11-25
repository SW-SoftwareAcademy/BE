package com.jogakbo.domain.notification.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.common.entity.OperationAuditLog;
import com.jogakbo.domain.common.repository.OperationAuditLogRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.notification.dto.request.ArtistOperationNoticeRequest;
import com.jogakbo.domain.notification.dto.response.ArtistOperationNoticeResponse;
import com.jogakbo.domain.notification.entity.ArtistOperationNotice;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.entity.OperationEmail;
import com.jogakbo.domain.notification.exception.NotificationErrorCode;
import com.jogakbo.domain.notification.repository.ArtistOperationNoticeRepository;
import com.jogakbo.domain.notification.repository.OperationEmailRepository;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.global.common.IdempotencyKeys;
import com.jogakbo.global.exception.CustomException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 관리자 → 공동제작 작가 운영 알림(B13). 수신 작가는 서버가 공동제작에서 정하고, 앱 알림함 저장과 이메일 발송 기록을
 * 같은 트랜잭션에 남긴다. 이메일은 커밋 뒤 발송하며 실패해도 알림 처리를 다시 실행하지 않는다.
 */
@Service
@RequiredArgsConstructor
public class ArtistOperationNoticeService {
    static final String EMAIL_PURPOSE = "ARTIST_OPERATION_NOTICE";

    private final MemberAccess members;
    private final ArtistOperationNoticeRepository notices;
    private final NotificationPublisher notifications;
    private final OperationEmailService emails;
    private final OperationEmailRepository emailRecords;
    private final OperationAuditLogRepository audits;
    private final EntityManager em;
    private final ObjectMapper json;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ArtistOperationNoticeResponse send(Long adminId, Long projectId, ArtistOperationNoticeRequest request, String idempotencyKey) {
        Member admin = members.lockAdmin(adminId);
        String keyHash = IdempotencyKeys.hashKey(idempotencyKey);
        String content = request.content().strip();
        String fingerprint = IdempotencyKeys.fingerprint(json, "ARTIST_NOTICE", projectId, request.type(), content, request.expectedVersion());
        if (keyHash != null) {
            var previous = notices.findByActorIdAndKeyHash(adminId, keyHash);
            if (previous.isPresent()) {
                if (!fingerprint.equals(previous.get().getFingerprint())) throw conflict();
                return response(previous.get(), em.find(Project.class, projectId));
            }
        }
        Project project = em.find(Project.class, projectId, LockModeType.PESSIMISTIC_WRITE);
        if (project == null) throw new CustomException(NotificationErrorCode.TARGET_NOT_FOUND);
        if (project.getVersion() != request.expectedVersion() || project.getStatus() == ProjectStatus.TAKEN_DOWN) throw conflict();
        Member artistMember = project.getArtist().getMember();
        if (artistMember.getStatus() != MemberStatus.ACTIVE || artistMember.getRole() != MemberRole.USER) throw conflict();
        Long notificationId = notifications.publish(artistMember.getId(), new NotificationPublisher.Notice(
                Notification.Type.OPERATION_NOTICE, Notification.TargetType.PROJECT, project.getId(),
                NotificationPublisher.PushPreference.GENERAL, null),
                language -> ArtistOperationNotices.text(request.type(), content, language));
        var notice = notices.save(new ArtistOperationNotice(project.getId(), project.getArtist().getId(), artistMember.getId(),
                request.type(), content, adminId, notificationId, keyHash, fingerprint, LocalDateTime.now()));
        var text = ArtistOperationNotices.text(request.type(), content, artistMember.getPreferredLanguage());
        OperationEmail email = emails.queue(artistMember.getId(), EMAIL_PURPOSE, notice.getId(), "[JOGAKBO] " + text.title(),
                project.getTitle() + "\n\n" + content);
        var audit = audits.save(OperationAuditLog.operation("PROJECT", "ARTIST_NOTIFICATION_SENT", "PROJECT", project.getId(),
                project.getTitle(), adminId, admin.getNickname(), "작가에게 알림 · " + request.type().name(), content,
                Map.of("projectStatus", project.getStatus().name()),
                Map.of("noticeId", notice.getId(), "type", request.type().name(),
                        "followUpDueAt", String.valueOf(notice.getFollowUpDueAt())),
                Map.of("artist", 1, "inApp", 1, "email", 1, "notificationId", notificationId), null));
        notice.record(email.getId(), audit.getId());
        return response(notice, project);
    }

    private ArtistOperationNoticeResponse response(ArtistOperationNotice notice, Project project) {
        String emailStatus = notice.getEmailId() == null ? null
                : emailRecords.findById(notice.getEmailId()).map(email -> email.getStatus().name()).orElse(null);
        return new ArtistOperationNoticeResponse(notice.getId(), notice.getNotificationId(), notice.getProjectId(),
                new ArtistOperationNoticeResponse.Delivery("STORED", emailStatus), notice.getAuditLogId(), notice.getSentAt(),
                notice.getFollowUpDueAt(), ArtistOperationNotices.followUpStatus(notice, project, LocalDateTime.now()));
    }

    private static CustomException conflict() {
        return new CustomException(NotificationErrorCode.CONFLICT);
    }
}
