package com.jogakbo.domain.report.service;

import com.jogakbo.domain.common.entity.OperationAuditLog;
import com.jogakbo.domain.common.repository.OperationAuditLogRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.domain.report.dto.request.ProjectTakedownRequest;
import com.jogakbo.domain.report.dto.response.ProjectTakedownResponse;
import com.jogakbo.domain.report.entity.ModerationRefundWork;
import com.jogakbo.domain.report.entity.ReportTargetType;
import com.jogakbo.domain.report.repository.ModerationRefundWorkRepository;
import com.jogakbo.domain.report.repository.ReportTargetRepository;
import com.jogakbo.global.exception.CustomException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 관리자 직접 공동제작 내리기(B14). 모집·결제·제작 중인 배만 내리고 뱃표·결제·원문은 삭제하지 않는다.
 * 환불(REFUND-FLOW-20261125): 아직 발송하지 않은 나라의 PAID 결제를 전액 환불 대상으로 올리고, 카드는 커밋 뒤 자동 취소한다.
 */
@Service
@RequiredArgsConstructor
public class ProjectTakedownService {
    private final MemberAccess members;
    private final ModerationService moderation;
    private final ModerationRefundWorkRepository refunds;
    private final ReportTargetRepository reportTargets;
    private final OperationAuditLogRepository audits;
    private final EntityManager em;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProjectTakedownResponse takeDown(Long adminId, Long projectId, ProjectTakedownRequest request) {
        Member admin = members.lockAdmin(adminId);
        // 결제 승인·생명주기 작업과 같은 프로젝트 행 잠금으로 직렬화한다.
        Project project = em.find(Project.class, projectId, LockModeType.PESSIMISTIC_WRITE);
        if (project == null) throw new CustomException(ProjectErrorCode.STUDIO_PROJECT_NOT_FOUND);
        em.refresh(project, LockModeType.PESSIMISTIC_WRITE);
        if (project.getStatus() == ProjectStatus.TAKEN_DOWN) return existing(project);
        if (!ReportTargetAccess.ONGOING.contains(project.getStatus()) || project.getVersion() != request.expectedVersion()) {
            throw new CustomException(ProjectErrorCode.STUDIO_CONFLICT);
        }
        String reason = request.reason().strip();
        var before = new LinkedHashMap<String, Object>();
        before.put("projectStatus", project.getStatus().name());
        before.put("version", project.getVersion());
        var effect = moderation.takeDownDirectly(project, adminId, reason);
        // 열린 신고 화면이 오래된 허용 조치로 처리하지 않도록 신고 집계 버전을 올린다.
        reportTargets.findByTargetTypeAndTargetId(ReportTargetType.PROJECT, projectId).ifPresent(target -> target.changed());
        var after = new LinkedHashMap<String, Object>();
        after.put("projectStatus", ProjectStatus.TAKEN_DOWN.name());
        var audit = audits.save(OperationAuditLog.operation("PROJECT", "TAKE_DOWN_PROJECT", "PROJECT", project.getId(),
                project.getTitle(), adminId, admin.getNickname(), "공동제작 내리기", reason, before, after,
                Map.of("participants", effect.participantNotifications(), "artist", effect.artistNotifications()),
                Map.of("projectIds", effect.takenDownProjectIds(), "projects", effect.refundSummary())));
        Object summary = effect.refundSummary().get(project.getId().toString());
        Integer refundable = summary instanceof Map<?, ?> values && values.get("payments") instanceof Integer count ? count : null;
        return new ProjectTakedownResponse(project.getId(), ProjectStatus.TAKEN_DOWN.name(), refundStatus(projectId), refundable, audit.getId());
    }

    private ProjectTakedownResponse existing(Project project) {
        Long auditId = em.createQuery("""
                        select a.id from OperationAuditLog a
                        where a.targetType = 'PROJECT' and a.targetId = :id and a.actionType = 'TAKE_DOWN_PROJECT'
                        order by a.id desc
                        """, Long.class).setParameter("id", project.getId()).setMaxResults(1)
                .getResultStream().findFirst().orElse(null);
        return new ProjectTakedownResponse(project.getId(), ProjectStatus.TAKEN_DOWN.name(), refundStatus(project.getId()), null, auditId);
    }

    private String refundStatus(Long projectId) {
        return refunds.findByProjectId(projectId).map(ModerationRefundWork::getStatus).orElse("POLICY_PENDING");
    }
}
