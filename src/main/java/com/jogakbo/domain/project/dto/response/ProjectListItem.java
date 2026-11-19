package com.jogakbo.domain.project.dto.response;

import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;

import java.time.LocalDateTime;

public record ProjectListItem(
        Long projectId,
        String title,
        String artistName,
        String thumbnailUrl,
        ProjectStatus status,
        int unitPrice,
        long achievementRate,
        long fundedAmount,
        long goalAmount,
        int currentQuantity,
        LocalDateTime deadline,
        Long participantCount,
        Long paidCount,
        LocalDateTime paymentDeadline,
        String expectedShippingText
) {
    public static ProjectListItem from(Project project, long participants, long paidCount) {
        boolean payment = project.getStatus() == ProjectStatus.PAYMENT;
        boolean showShipping = project.getStatus() == ProjectStatus.PRODUCTION && project.getExpectedShippingDate() != null;
        String thumbnail = project.getImageUrls().isEmpty() ? null : project.getImageUrls().getFirst();
        return new ProjectListItem(project.getId(), project.getTitle(), project.getArtist().getArtistName(),
                thumbnail, project.getStatus(), project.getUnitPrice(), project.getAchievementRate(),
                project.getFundedAmount(), project.getGoalAmount(), project.getCurrentQuantity(),
                project.getFundingEndAt(), participants, payment ? paidCount : null, payment ? project.getPaymentDeadline() : null,
                showShipping ? project.getExpectedShippingDate().getMonthValue() + "월 발송 예정" : null);
    }
}
