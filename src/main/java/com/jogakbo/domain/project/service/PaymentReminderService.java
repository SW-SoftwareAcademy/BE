package com.jogakbo.domain.project.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.auth.exception.RetryAfterException;
import com.jogakbo.domain.member.entity.*;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.service.NotificationPublisher;
import com.jogakbo.domain.participation.entity.*;
import com.jogakbo.domain.project.entity.*;
import com.jogakbo.domain.project.dto.request.PaymentReminderRequest;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.global.common.IdempotencyKeys;
import com.jogakbo.global.exception.*;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
public class PaymentReminderService {
    public static final int REMINDER_INTERVAL_HOURS=PaymentReminder.REMINDER_INTERVAL_HOURS;
    private final MemberAccess members;
    private final ArtistRepository artists;
    private final ProjectStudioAccess studio;
    private final NotificationPublisher notifications;
    private final EntityManager em;
    private final ObjectMapper json;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result send(Long memberId, Long projectId, String key, PaymentReminderRequest input) {
        Member actor = em.find(Member.class, memberId);
        if (actor == null) throw new CustomException(GlobalErrorCode.AUTHENTICATION_REQUIRED);
        Project project;
        if (actor.getRole() == MemberRole.ADMIN) {
            members.lockAdmin(memberId);
            Project found = em.find(Project.class, projectId);
            if (found == null) throw ProjectStudioAccess.notFound();
            members.lockUser(found.getArtist().getMember().getId());
            em.lock(found.getArtist(), LockModeType.PESSIMISTIC_WRITE);
            project = em.find(Project.class, projectId, LockModeType.PESSIMISTIC_WRITE);
            em.refresh(project, LockModeType.PESSIMISTIC_WRITE);
        } else {
            var artist = studio.artist(memberId, true);
            artists.findLockedByMemberId(memberId).orElseThrow(ProjectStudioAccess::notFound);
            if (input.participationIds() != null) throw new InvalidInputException("participationIds: 관리자만 지정할 수 있습니다.");
            project = studio.lockOwned(projectId, artist.getId());
        }
        String hash = IdempotencyKeys.hashKey(key);
        String fingerprint = IdempotencyKeys.fingerprint(json, projectId, input);
        if (hash != null) {
            var previous = em.createQuery("select r from PaymentReminder r where r.actorMemberId=:id and r.keyHash=:key", PaymentReminder.class)
                    .setParameter("id", memberId).setParameter("key", hash).getResultStream().findFirst();
            if (previous.isPresent()) {
                if (!previous.get().getFingerprint().equals(fingerprint)) throw conflict();
                return result(previous.get());
            }
        }
        LocalDateTime now = LocalDateTime.now();
        if (!project.isAcceptingWaitlist(now) || project.getVersion() != input.expectedVersion()) throw conflict();
        if (input.participationIds() != null) {
            long count = em.createQuery("select count(t) from Participation t where t.project.id=:p and t.id in :ids", Long.class)
                    .setParameter("p", projectId).setParameter("ids", input.participationIds()).getSingleResult();
            if (count != input.participationIds().stream().distinct().count()) throw ProjectStudioAccess.notFound();
        }
        var targets = pending(projectId, now).stream()
                .filter(t -> input.participationIds() == null || input.participationIds().contains(t.getId())).toList();
        LocalDateTime next = nextAvailableAt(projectId);
        if (targets.isEmpty()) {
            var empty = new PaymentReminder(projectId, memberId, actor.getRole().name(), 0, 0, now, hash, fingerprint, next);
            em.persist(empty);
            return result(empty);
        }
        if (next != null && now.isBefore(next)) {
            throw new RetryAfterException(ProjectErrorCode.REMINDER_COOLDOWN, Duration.between(now, next).toSeconds(),
                    Map.of("nextAvailableAt", next, "nextReminderAvailableAt", next));
        }
        var unique = new LinkedHashMap<Long, Participation>();
        targets.forEach(t -> unique.putIfAbsent(t.getMemberId(), t));
        for (var ticket : unique.values()) {
            notifications.publish(ticket.getMemberId(), new NotificationPublisher.Notice(Notification.Type.PAYMENT_REQUEST,
                    Notification.TargetType.PARTICIPATION, ticket.getId(), NotificationPublisher.PushPreference.PAYMENT, null),
                    lang -> new NotificationPublisher.Text(switch(lang) {
                        case "en" -> "Your payment is waiting";
                        case "ja" -> "お支払いをお待ちしています";
                        case "fil" -> "Hinihintay ang iyong bayad";
                        default -> "결제를 기다리고 있어요";
                    }, project.getTitle()));
        }
        var reminder = new PaymentReminder(projectId, memberId, actor.getRole().name(), unique.size(),
                targets.stream().mapToInt(Participation::getQuantity).sum(), now, hash, fingerprint, next);
        em.persist(reminder);
        return result(reminder);
    }

    public List<Participation> pending(Long projectId, LocalDateTime now) {
        return em.createQuery("""
                select t from Participation t, ParticipationPayment p, Member m
                where t.project.id=:id and p.participationId=t.id and m.id=t.memberId
                  and t.status=:pending and p.status in :states and p.paymentDeadline>:now
                  and p.paidAt is null and (p.lastFailureCode is null or p.lastFailureCode not in
                    ('CARD_APPROVAL_REVIEW','CARD_CANCELLATION_PENDING','CARD_APPROVAL_CANCELLED'))
                  and m.role=:role and m.status=:active order by t.id
                """, Participation.class).setParameter("id", projectId).setParameter("pending", ParticipationStatus.PAYMENT_PENDING)
                .setParameter("states", List.of(ParticipationPayment.Status.WAITING, ParticipationPayment.Status.ACTION_REQUIRED, ParticipationPayment.Status.FAILED))
                .setParameter("now", now).setParameter("role", MemberRole.USER).setParameter("active", MemberStatus.ACTIVE)
                .getResultStream().filter(t -> t.defaultPaymentDeadline() != null && now.isBefore(t.defaultPaymentDeadline())).toList();
    }

    public LocalDateTime nextAvailableAt(Long projectId) {
        LocalDateTime last = em.createQuery("select max(r.sentAt) from PaymentReminder r where r.projectId=:id and r.recipientCount>0", LocalDateTime.class)
                .setParameter("id", projectId).getSingleResult();
        return last == null ? null : last.plusHours(REMINDER_INTERVAL_HOURS);
    }
    private static CustomException conflict() { return new CustomException(ProjectErrorCode.STUDIO_CONFLICT); }
    private static Result result(PaymentReminder r) {
        return new Result(r.getProjectId(), r.getRecipientCount(), r.getRecipientCount(), r.getRecipientQuantity(),
                r.getRecipientCount() == 0 ? null : r.getSentAt(), r.getNextAvailableAt(), r.getNextAvailableAt());
    }
    public record Result(Long projectId, int notifiedCount, int sentCount, int sentQuantity, LocalDateTime sentAt,
                         LocalDateTime nextReminderAvailableAt, LocalDateTime nextAvailableAt) {
        @com.fasterxml.jackson.annotation.JsonProperty("recipientCount")
        @io.swagger.v3.oas.annotations.media.Schema(description = "인앱 결제 알림 저장 대상의 중복 제거 회원 수. FCM 기기 수신 보장은 아닙니다")
        public int recipientCount() { return notifiedCount; }
    }
}
