package com.jogakbo.domain.report.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jogakbo.domain.report.entity.*;
import com.jogakbo.global.common.PageInfo;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;

public final class ReportResponses {
    private ReportResponses() {}
    @Schema(name = "ReportReceived", description = "신고자 정보와 접수 내용을 작가에게 공개하지 않습니다.")
    public record Received(Long reportId, Report.Status status, LocalDateTime createdAt) {}
    public record Search(List<Item> content, PageInfo pageInfo, Counts counts) {}
    public record Counts(long pendingTargets, @JsonProperty("PROJECT") long project,
                         @JsonProperty("ARTIST") long artist, @JsonProperty("POST") long post,
                         @JsonProperty("REVIEW") long review) {}
    public record Item(ReportTargetType targetType, Long targetId, String targetTitle, long pendingReportCount,
                       LocalDateTime oldestReportedAt, List<String> reasonSummary, Long artistId,
                       String artistName, String thumbnailUrl) {}
    @Schema(name = "AdminReportDetail", description = "활성 관리자 전용. 신고만으로 위반을 확정하지 않습니다. version은 신고 집계 버전입니다.")
    public record Detail(ReportTargetType targetType, Long targetId, long version, List<Reception> reports,
                         Artist artist, List<ReportAction> allowedActions, Target target, List<Resolution> resolutionHistory, String thumbnailUrl, String artistName) {}
    public record Reception(Long reportId, String reason, String detail, String reporterNickname,
                            LocalDateTime createdAt, Report.Status status) {}
    public record Artist(Long artistId, int warningCount, boolean verified, long activeProjectCount,
                         long previousReportCount, List<Warning> warningHistory) {}
    public record Warning(Long resolutionId, String reason, Long actorId, LocalDateTime createdAt, String actorName) {}
    public record Resolution(Long resolutionId, ReportAction action, String reason, LocalDateTime createdAt, Long actorId, String actorName) {}
    public record Target(ReportTargetType type, Long id, String title, String projectStatus, Long participantCount,
                         Long projectId, String authorNickname, String content, String visibility) {}
    public record Resolved(ReportTargetType targetType, Long targetId, List<Long> processedReportIds,
                           ReportAction action, Long auditLogId) {}
}
