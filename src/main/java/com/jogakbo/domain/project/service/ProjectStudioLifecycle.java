package com.jogakbo.domain.project.service;

import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.participation.service.FundingLifecycleService;
import com.jogakbo.domain.project.dto.request.ProjectStatusUpdate;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ProjectStudioLifecycle {
    private final ProjectStudioAccess access;
    private final FundingLifecycleService funding;
    private final ParticipationRepository tickets;
    private final ProjectDepartureNotifications departureNotifications;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void change(Long memberId, Long projectId, ProjectStatusUpdate request) {
        var project = access.lockOwned(projectId, access.artist(memberId, true).getId());
        if (project.getVersion() != request.expectedVersion()) throw conflict();

        var now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        var deadline = request.deadline() == null ? null : request.deadline().truncatedTo(ChronoUnit.SECONDS);
        if (deadline != null && request.action() != ProjectStatusUpdate.Action.EXTEND_RECRUITMENT
                && request.action() != ProjectStatusUpdate.Action.EXTEND_PAYMENT) {
            throw new InvalidInputException("deadline: 연장할 때만 입력해 주세요.");
        }
        if (request.action() == ProjectStatusUpdate.Action.COMPLETE_PAYMENT && !project.canCompletePayment(now)) {
            throw conflict();
        }
        funding.advanceLocked(project, now);
        switch (request.action()) {
            case EXTEND_RECRUITMENT -> {
                requireDecision(project, "GOAL_NOT_REACHED");
                validateDeadline(deadline, project.getFundingEndAt(), now);
                var paymentDuration = project.getPaymentDeadline() == null ? Duration.ofHours(Project.DEFAULT_PAYMENT_WINDOW_HOURS)
                        : Duration.between(project.getFundingEndAt(), project.getPaymentDeadline());
                if (deadline.plus(paymentDuration).getYear() > 9999) {
                    throw new InvalidInputException("deadline: 전체 결제 기한을 설정할 수 있는 날짜를 선택해 주세요.");
                }
                requireShippingAfter(project, deadline.plus(paymentDuration));
                project.extendRecruitment(deadline);
            }
            case EXTEND_PAYMENT -> {
                requireDecision(project, "PAYMENT_INCOMPLETE");
                validateDeadline(deadline, project.getPaymentDeadline(), now);
                requireShippingAfter(project, deadline);
                funding.extendPaymentLocked(project, deadline, now);
            }
            case CONFIRM_FAILURE -> {
                if (project.getFailureDecisionPendingAt() == null) throw conflict();
                funding.confirmFailureLocked(project, now);
            }
            case COMPLETE_PAYMENT -> {
                // 목표를 채운 배는 위의 advanceLocked 가 이 요청에서 이미 결제를 마감한다.
                if (project.getPaymentCompletedAt() == null) {
                    if (!project.canCompletePayment(now)) throw conflict();
                    funding.completePaymentLocked(project, now);
                }
            }
            case START_PRODUCTION -> {
                if (!project.isReadyForProduction()) throw conflict();
                startProductionLocked(project, now);
            }
            case COMPLETE_PRODUCTION -> {
                if (project.getStatus() != ProjectStatus.PRODUCTION || project.getProductionCompletedAt() != null) {
                    throw conflict();
                }
                project.completeProduction(now);
                departureNotifications.publish(project);
            }
        }
    }

    public void startProductionLocked(Project project, LocalDateTime now) {
        project.startProduction(now);
        tickets.findPaidShipmentTickets(project.getId()).stream()
                .filter(ticket -> ticket.getStatus() == ParticipationStatus.DEPARTURE_PENDING)
                .forEach(Participation::startProduction);
    }

    private static void requireDecision(Project project, String reason) {
        if (project.getFailureDecisionPendingAt() == null || !reason.equals(project.getFailureReason())) throw conflict();
    }

    private static void validateDeadline(LocalDateTime deadline, LocalDateTime current, LocalDateTime now) {
        if (deadline == null || deadline.getYear() > 9999 || !deadline.isAfter(now) || !deadline.isAfter(current)) {
            throw new InvalidInputException("deadline: 현재 시각과 기존 마감 이후의 유효한 시각을 입력해 주세요.");
        }
    }

    /** 연장한 결제 마감이 예상 발송일에 닿으면 결제 중에 발송 기한이 지나므로 날짜를 먼저 바꾸게 한다. */
    private static void requireShippingAfter(Project project, LocalDateTime paymentEnd) {
        var shippingDate = project.getExpectedShippingDate();
        if (shippingDate != null && !Project.shipsAfter(shippingDate, paymentEnd)) {
            throw new CustomException(ProjectErrorCode.SHIPPING_DATE_CONFLICT,
                    Map.of("expectedShippingDate", shippingDate, "paymentDeadline", paymentEnd));
        }
    }

    private static CustomException conflict() {
        return new CustomException(ProjectErrorCode.STUDIO_CONFLICT);
    }
}
