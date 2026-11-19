package com.jogakbo.domain.project.dto.response;

import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;

import java.time.LocalDateTime;
import java.util.List;

public record ProjectRegistered(Long projectId, ProjectStatus status, int unitPrice, List<Project.PriceTier> priceTiers,
                                long goalAmount, int goalQuantity, LocalDateTime fundingEndAt,
                                long operationPolicyVersion) {
    public static ProjectRegistered from(Project project) {
        return new ProjectRegistered(project.getId(), ProjectStatus.RECRUITING, project.priceAt(1),
                project.getPriceTiers(), project.getGoalAmount(), project.getGoalQuantity(), project.getFundingEndAt(),
                project.getOperationPolicyVersion());
    }
}
