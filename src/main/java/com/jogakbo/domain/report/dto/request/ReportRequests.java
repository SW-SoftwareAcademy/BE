package com.jogakbo.domain.report.dto.request;

import com.jogakbo.domain.report.entity.*;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.util.List;

public final class ReportRequests {
    private ReportRequests() {}
    @Schema(name = "SubmitProjectReport")
    public record Submit(@NotNull @Schema(allowableValues = "PROJECT") ReportTargetType targetType,
                         @NotNull @Positive Long targetId, @NotNull Report.Reason reason,
                         @Size(max = 500) String detail) {}
    @Schema(name = "ResolveReports")
    public record Resolution(@NotEmpty @Size(max = 100) List<@NotNull @Positive Long> reportIds,
                             @NotNull ReportAction action,
                             @Size(max = 500) @Schema(description = "WARN_ARTIST·TAKE_DOWN_PROJECT만 필수. 나머지는 서버 조치명을 감사 사유로 기록") String reason,
                             @NotNull @PositiveOrZero Long expectedVersion) {}
}
