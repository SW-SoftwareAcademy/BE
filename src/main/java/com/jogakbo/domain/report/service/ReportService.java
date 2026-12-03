package com.jogakbo.domain.report.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.common.entity.OperationAuditLog;
import com.jogakbo.domain.common.repository.OperationAuditLogRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.domain.report.dto.request.ReportRequests;
import com.jogakbo.domain.report.dto.response.ReportResponses;
import com.jogakbo.domain.report.entity.*;
import com.jogakbo.domain.report.exception.ReportErrorCode;
import com.jogakbo.domain.report.repository.*;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

@Service
@RequiredArgsConstructor
public class ReportService {
    private final MemberAccess members;
    private final ReportTargetAccess access;
    private final ReportTargetRepository targets;
    private final ReportRepository reports;
    private final ReportResolutionRepository resolutions;
    private final ReportResolutionKeyRepository resolutionKeys;
    private final OperationAuditLogRepository audits;
    private final ModerationService moderation;
    private final ObjectMapper json;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReportResponses.Received submit(Long memberId, ReportRequests.Submit request) {
        Member reporter = members.findUser(memberId);
        if (request.targetType() != ReportTargetType.PROJECT) throw new InvalidInputException("targetType: PROJECT만 신고할 수 있습니다.");
        ReportTargetAccess.View view;
        try { view = access.lock(request.targetType(), request.targetId()); }
        catch (CustomException ex) {
            if (ex.getErrorCode() == ReportErrorCode.TARGET_NOT_FOUND) throw new CustomException(ProjectErrorCode.PROJECT_NOT_FOUND);
            throw ex;
        }
        ReportTarget target = targets.findByTargetTypeAndTargetId(request.targetType(), request.targetId())
                .orElseGet(() -> targets.save(new ReportTarget(request.targetType(), request.targetId(), view.artist().getId(), view.title())));
        if (reports.existsByTargetIdAndReporterIdAndStatus(target.getId(), memberId, Report.Status.RECEIVED)) {
            throw new CustomException(ReportErrorCode.ALREADY_REPORTED);
        }
        Report report = reports.save(new Report(target, memberId, reporter.getNickname(), request.reason().name(), request.detail()));
        target.changed();
        return new ReportResponses.Received(report.getId(), report.getStatus(), report.getCreatedAt());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReportResponses.Resolved resolve(Long adminId, ReportTargetType type, Long id,
                                            ReportRequests.Resolution request, String idempotencyKey) {
        Member admin = members.lockAdmin(adminId);
        if (new HashSet<>(request.reportIds()).size() != request.reportIds().size()) throw new InvalidInputException("reportIds: 중복 ID를 제거해 주세요.");
        if ((request.action() == ReportAction.WARN_ARTIST || request.action() == ReportAction.TAKE_DOWN_PROJECT)
                && (request.reason() == null || request.reason().isBlank())) throw new InvalidInputException("reason: 조치 사유가 필요합니다.");
        if (idempotencyKey != null && (idempotencyKey.isBlank() || idempotencyKey.length() > 128)) throw new InvalidInputException("Idempotency-Key: 1~128자가 필요합니다.");
        var view = access.lock(type, id);
        ReportTarget target = targets.findByTargetTypeAndTargetId(type, id).orElseThrow(ReportTargetAccess::notFound);
        List<Long> ids = request.reportIds().stream().sorted().toList();
        String reason = request.action() == ReportAction.WARN_ARTIST || request.action() == ReportAction.TAKE_DOWN_PROJECT
                ? request.reason() : request.action().name();
        String fingerprint = fingerprint(type, id, ids, request, reason);
        String keyHash = idempotencyKey == null ? null : hash(idempotencyKey);
        if (keyHash != null) {
            var keyed = resolutionKeys.findByActorIdAndKeyHash(adminId, keyHash).map(ReportResolutionKey::getResolution)
                    .or(() -> resolutions.findByActorIdAndKeyHash(adminId, keyHash));
            if (keyed.isPresent()) {
                if (!keyed.get().getFingerprint().equals(fingerprint)) throw conflict();
                return result(target, keyed.get());
            }
        }
        var previous = resolutions.findByActorIdAndFingerprint(adminId, fingerprint);
        if (previous.isPresent()) {
            if (keyHash != null) resolutionKeys.save(new ReportResolutionKey(previous.get(), keyHash));
            return result(target, previous.get());
        }
        if (target.getRevision() != request.expectedVersion()) throw conflict();
        if (!access.allowed(view).contains(request.action())) throw conflict();
        List<Report> selected = reports.findByTargetIdAndStatusOrderByCreatedAtAscIdAsc(target.getId(), Report.Status.RECEIVED)
                .stream().filter(report -> ids.contains(report.getId())).toList();
        if (selected.size() != ids.size()) throw conflict();
        var before = new LinkedHashMap<>(snapshot(view, target));
        var resolution = resolutions.save(new ReportResolution(adminId, view.artist().getId(), target.getId(), fingerprint,
                keyHash, request.action(), reason, ids));
        if (keyHash != null) resolutionKeys.save(new ReportResolutionKey(resolution, keyHash));
        var effect = moderation.apply(view, request.action(), adminId, reason);
        before.put("projectStates", effect.previousProjectStates());
        before.put("reportStates", ids.stream().collect(java.util.stream.Collectors.toMap(Object::toString, ignored -> "RECEIVED")));
        int reporterNotifications = 0;
        for (Report report : selected) {
            report.process(resolution.getId(), request.action(), adminId);
            reporterNotifications += moderation.reporterResult(report, request.action());
        }
        if (request.action() == ReportAction.WARN_ARTIST || request.action() == ReportAction.REVOKE_VERIFICATION) {
            // The warning count/actions in every target detail changed, including other projects by this artist.
            targets.findAllByArtistId(view.artist().getId()).forEach(ReportTarget::changed);
        } else target.changed();
        var after = new LinkedHashMap<>(snapshot(view, target));
        after.put("processedReportIds", ids);
        after.put("reportStates", ids.stream().collect(java.util.stream.Collectors.toMap(Object::toString, ignored -> "PROCESSED")));
        after.put("takenDownProjectIds", effect.takenDownProjectIds());
        Map<String, Object> refunds = effect.takenDownProjectIds().isEmpty() ? null
                : Map.of("projectIds", effect.takenDownProjectIds(), "projects", effect.refundSummary());
        var audit = audits.save(OperationAuditLog.moderation(request.action().name(), type.name(), id, view.title(),
                adminId, admin.getNickname(), reason, before, after,
                Map.of("participants", effect.participantNotifications(), "reporters", reporterNotifications,
                        "artist", effect.artistNotifications()), refunds));
        resolution.recordAudit(audit.getId());
        return result(target, resolution);
    }

    private Map<String, Object> snapshot(ReportTargetAccess.View view, ReportTarget target) {
        var values = new LinkedHashMap<String, Object>();
        values.put("version", target.getRevision());
        values.put("warningCount", view.artist().getWarningCount());
        values.put("verified", view.artist().isVerified());
        values.put("artistStatus", Objects.toString(view.artist().getMember().getArtistStatus(), "NOT_SUBMITTED"));
        values.put("visibility", view.hidden() ? "HIDDEN" : "VISIBLE");
        if (view.project() != null) values.put("projectStatus", view.project().getStatus().name());
        return values;
    }

    private String fingerprint(ReportTargetType type, Long id, List<Long> ids, ReportRequests.Resolution request, String reason) {
        try { return hash(json.writeValueAsString(List.of(type, id, ids, request.action(), reason, request.expectedVersion()))); }
        catch (JsonProcessingException ex) { throw new IllegalStateException("신고 요청 식별 실패", ex); }
    }
    private static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
    private static ReportResponses.Resolved result(ReportTarget target, ReportResolution resolution) {
        return new ReportResponses.Resolved(target.getTargetType(), target.getTargetId(), resolution.getReportIds(), resolution.getAction(), resolution.getAuditLogId());
    }
    static CustomException conflict() { return new CustomException(ReportErrorCode.CONFLICT); }
}
