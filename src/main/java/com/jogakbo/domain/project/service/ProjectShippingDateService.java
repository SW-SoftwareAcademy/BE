package com.jogakbo.domain.project.service;

import com.jogakbo.domain.participation.service.FundingLifecycleService;
import com.jogakbo.domain.project.dto.request.ProjectShippingDateUpdate;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.domain.web3.service.EscrowOrderRegistry;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

@Service
@RequiredArgsConstructor
public class ProjectShippingDateService {
    private final ProjectStudioAccess access;
    private final FundingLifecycleService funding;
    private final EscrowOrderRegistry escrowOrders;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void change(Long memberId, Long projectId, ProjectShippingDateUpdate request) {
        var project = access.lockOwned(projectId, access.artist(memberId, true).getId());
        if (project.getVersion() != request.expectedVersion()) throw conflict();

        var now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        funding.advanceLocked(project, now);
        if (!project.canChangeShippingDate()) throw conflict();
        var date = request.expectedShippingDate();
        if (!date.isAfter(Project.shippingCalendarDate(now)) || date.getYear() > 9999
                || !Project.shipsAfter(date, Project.paymentEnd(project.getFundingEndAt(), project.getPaymentDeadline()))) {
            throw new InvalidInputException("expectedShippingDate: 예상 발송일은 오늘과 결제 마감 날짜보다 뒤여야 합니다.");
        }
        project.changeExpectedShippingDate(date);
        escrowOrders.reschedule(project);
    }

    private static CustomException conflict() {
        return new CustomException(ProjectErrorCode.STUDIO_CONFLICT);
    }
}
