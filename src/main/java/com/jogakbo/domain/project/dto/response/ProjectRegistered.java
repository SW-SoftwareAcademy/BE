package com.jogakbo.domain.project.dto.response;

import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

public record ProjectRegistered(
        @Schema(example = "21") Long projectId,
        @Schema(example = "RECRUITING") ProjectStatus status,
        @Schema(example = "12000") int unitPrice,
        List<Project.PriceTier> priceTiers,
        @Schema(example = "360000") long goalAmount,
        @Schema(example = "30") int goalQuantity,
        @Schema(example = "2026-12-31T23:59:59") LocalDateTime fundingEndAt,
        @Schema(example = "4") long operationPolicyVersion,
        @Schema(example = "2027-01-02T23:59:59") LocalDateTime paymentDeadline
) {
    public static ProjectRegistered from(Project project) {
        return new ProjectRegistered(project.getId(), ProjectStatus.RECRUITING, project.priceAt(1),
                project.getPriceTiers(), project.getGoalAmount(), project.getGoalQuantity(), project.getFundingEndAt(),
                project.getOperationPolicyVersion(), project.getPaymentDeadline());
    }
}
