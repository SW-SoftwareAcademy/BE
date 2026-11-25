package com.jogakbo.domain.member.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.common.entity.OperationAuditLog;
import com.jogakbo.domain.common.repository.OperationAuditLogRepository;
import com.jogakbo.domain.member.dto.request.AdminMemberRequests;
import com.jogakbo.domain.member.dto.response.AdminMemberResponses.*;
import com.jogakbo.domain.member.entity.*;
import com.jogakbo.domain.member.exception.MemberErrorCode;
import com.jogakbo.domain.member.repository.AdminMemberMemoRepository;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.member.repository.MemberSanctionRepository;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.repository.OperationEmailRepository;
import com.jogakbo.domain.notification.service.NotificationPublisher;
import com.jogakbo.domain.notification.service.OperationEmailService;
import com.jogakbo.global.common.IdempotencyKeys;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 관리자 회원 정지·해제·메모. 관리자 → 대상 회원 순서로 잠그고, 버전·상태를 잠금 아래 다시 확인한다.
 * 같은 관리자·같은 Idempotency-Key·같은 요청은 처음 결과를 다시 돌려주고, 키를 다른 요청에 쓰면 409다.
 */
@Service
@RequiredArgsConstructor
public class AdminMemberService {
    static final String EMAIL_PURPOSE = "MEMBER_SUSPENSION";

    private final MemberAccess access;
    private final MemberRepository members;
    private final MemberSanctionRepository sanctions;
    private final AdminMemberMemoRepository memos;
    private final OperationAuditLogRepository audits;
    private final SessionService sessions;
    private final NotificationPublisher notifications;
    private final OperationEmailService emails;
    private final OperationEmailRepository emailRecords;
    private final ObjectMapper json;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Suspended suspend(Long adminId, Long memberId, AdminMemberRequests.Suspension request, String idempotencyKey) {
        Member admin = access.lockAdmin(adminId);
        String keyHash = IdempotencyKeys.hashKey(idempotencyKey);
        String reason = request.reason().strip();
        String fingerprint = IdempotencyKeys.fingerprint(json, "SUSPEND", memberId, request.duration(), reason, request.expectedVersion());
        if (keyHash != null) {
            Optional<MemberSanction> previous = sanctions.findByActorIdAndKeyHash(adminId, keyHash);
            if (previous.isPresent()) {
                if (!fingerprint.equals(previous.get().getFingerprint())) throw conflict();
                return suspended(previous.get(), members.findById(memberId).orElseThrow(MemberErrorCodeHolder::notFound));
            }
        }
        Member member = lockTarget(memberId);
        if (member.getStatus() != MemberStatus.ACTIVE || member.getSanctionVersion() != request.expectedVersion()) throw conflict();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime until = switch (request.duration()) {
            case DAYS_7 -> now.plusDays(7);
            case DAYS_30 -> now.plusDays(30);
            case INDEFINITE -> null;
        };
        var before = state(member);
        // 알림함 저장은 활성 회원만 받으므로 상태 변경 전에 같은 트랜잭션으로 저장한다. 세션 폐기 뒤 푸시는 전달되지 않는다.
        Long notificationId = notifications.publish(member.getId(), new NotificationPublisher.Notice(Notification.Type.ACCOUNT_NOTICE,
                null, null, NotificationPublisher.PushPreference.GENERAL, null),
                language -> AdminMemberMessages.suspended(request.duration(), until, reason, language));
        member.suspend(until);
        sessions.revokeAll(member);
        MemberSanction sanction = sanctions.save(MemberSanction.suspension(member.getId(), request.duration(), reason, until,
                adminId, keyHash, fingerprint, now));
        var mail = AdminMemberMessages.suspendedEmail(request.duration(), until, reason, member.getPreferredLanguage());
        emails.queue(member.getId(), EMAIL_PURPOSE, sanction.getId(), mail.subject(), mail.body());
        var audit = audits.save(OperationAuditLog.operation("MEMBER", "MEMBER_SUSPENDED", "MEMBER", member.getId(),
                member.getNickname(), adminId, admin.getNickname(), "계정 정지 · " + request.duration().name(), reason,
                before, state(member), Map.of("inApp", 1, "email", 1, "notificationId", notificationId), null));
        sanction.recordAudit(audit.getId());
        return suspended(sanction, member);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Lifted lift(Long adminId, Long memberId, AdminMemberRequests.Lift request) {
        Member admin = access.lockAdmin(adminId);
        Member member = lockTarget(memberId);
        if (member.getStatus() != MemberStatus.SUSPENDED || member.getSanctionVersion() != request.expectedVersion()) throw conflict();
        var before = state(member);
        LocalDateTime previousUntil = member.getSuspendedUntil();
        member.liftSuspension();
        MemberSanction sanction = sanctions.save(MemberSanction.lifted(member.getId(), MemberSanction.Type.SUSPENSION_LIFTED,
                adminId, previousUntil, LocalDateTime.now()));
        var audit = audits.save(OperationAuditLog.operation("MEMBER", "MEMBER_SUSPENSION_LIFTED", "MEMBER", member.getId(),
                member.getNickname(), adminId, admin.getNickname(), "계정 정지 해제", null, before, state(member), Map.of(), null));
        sanction.recordAudit(audit.getId());
        return new Lifted(member.getId(), member.getStatus().name(), member.getSuspendedUntil(), audit.getId());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public MemoCreated memo(Long adminId, Long memberId, AdminMemberRequests.Memo request, String idempotencyKey) {
        Member admin = access.lockAdmin(adminId);
        String keyHash = IdempotencyKeys.hashKey(idempotencyKey);
        String content = request.content().strip();
        String fingerprint = IdempotencyKeys.fingerprint(json, "MEMO", memberId, content);
        if (keyHash != null) {
            Optional<AdminMemberMemo> previous = memos.findByAuthorIdAndKeyHash(adminId, keyHash);
            if (previous.isPresent()) {
                if (!fingerprint.equals(previous.get().getFingerprint())) throw conflict();
                return created(previous.get());
            }
        }
        Member member = lockTarget(memberId);
        AdminMemberMemo memo = memos.save(new AdminMemberMemo(member.getId(), adminId, content, keyHash, fingerprint, LocalDateTime.now()));
        var audit = audits.save(OperationAuditLog.operation("MEMBER", "MEMBER_MEMO_ADDED", "MEMBER", member.getId(),
                member.getNickname(), adminId, admin.getNickname(), "관리자 메모 추가", null, Map.of(),
                Map.of("memoId", memo.getId()), Map.of(), null));
        memo.recordAudit(audit.getId());
        return created(memo);
    }

    private Member lockTarget(Long memberId) {
        return members.findLockedById(memberId).filter(member -> member.getRole() == MemberRole.USER)
                .orElseThrow(MemberErrorCodeHolder::notFound);
    }

    private Suspended suspended(MemberSanction sanction, Member member) {
        String emailStatus = emailRecords.findFirstByPurposeAndSourceIdOrderByIdAsc(EMAIL_PURPOSE, sanction.getId())
                .map(email -> email.getStatus().name()).orElse(null);
        return new Suspended(member.getId(), MemberStatus.SUSPENDED.name(), sanction.getSuspendedUntil(), sanction.getAuditLogId(),
                new Delivery("STORED", emailStatus));
    }

    private static MemoCreated created(AdminMemberMemo memo) {
        return new MemoCreated(memo.getId(), memo.getMemberId(), memo.getAuthorId(), memo.getCreatedAt());
    }

    private static Map<String, Object> state(Member member) {
        var values = new LinkedHashMap<String, Object>();
        values.put("status", member.getStatus().name());
        values.put("suspendedUntil", member.getSuspendedUntil() == null ? null : member.getSuspendedUntil().toString());
        values.put("version", member.getSanctionVersion());
        return values;
    }

    private static CustomException conflict() {
        return new CustomException(MemberErrorCode.MEMBER_CONFLICT);
    }

    static final class MemberErrorCodeHolder {
        private MemberErrorCodeHolder() {}

        static CustomException notFound() {
            return new CustomException(MemberErrorCode.MEMBER_NOT_FOUND);
        }
    }
}
