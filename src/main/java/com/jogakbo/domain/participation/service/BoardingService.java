package com.jogakbo.domain.participation.service;

import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.participation.dto.response.BoardingQuote;
import com.jogakbo.domain.participation.exception.ParticipationErrorCode;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectCountry;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.domain.project.repository.ProjectCountryRepository;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static com.jogakbo.domain.participation.entity.ParticipationStatus.WAITING;

@Service
@RequiredArgsConstructor
public class BoardingService {

    private final MemberAccess members;
    private final ProjectRepository projects;
    private final ProjectCountryRepository countries;
    private final ParticipationRepository tickets;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public BoardingQuote quote(Long memberId, long projectId, int quantity) {
        Member member = members.findFan(memberId);
        Project project = projects.findByIdAndStatusIn(projectId, ProjectStatus.VISIBLE_CONTENT)
                .orElseThrow(() -> new CustomException(ProjectErrorCode.PROJECT_NOT_FOUND));
        boolean waiting = validateProject(project, quantity, LocalDateTime.now());
        ProjectCountry country = destination(projectId, member.getCountryCode());
        long waitingCount = waiting ? tickets.countByProjectIdAndStatus(projectId, WAITING) : 0;
        Integer nextNumber = waiting ? tickets.lastWaitingNumber(projectId) + 1 : null;
        return BoardingPricing.calculate(project, country, quantity)
                .response(project, country, quantity, waiting, waitingCount, nextNumber);
    }

    private ProjectCountry destination(long projectId, String countryCode) {
        ProjectCountry country = countries.findByProjectIdAndCountryCode(projectId, countryCode)
                .orElseThrow(() -> new CustomException(ParticipationErrorCode.COUNTRY_UNAVAILABLE));
        if (country.getShippingTiers().isEmpty()) {
            throw new CustomException(ParticipationErrorCode.BOARDING_UNAVAILABLE);
        }
        return country;
    }

    private static boolean validateProject(Project project, int quantity, LocalDateTime now) {
        Integer limit = project.getMaxQuantityPerPerson();
        if (limit != null && quantity > limit) {
            throw new CustomException(ParticipationErrorCode.QUANTITY_LIMIT);
        }
        if (project.isAcceptingWaitlist(now)) {
            return true;
        }
        if (project.getStatus() != ProjectStatus.RECRUITING || now.isBefore(project.getFundingStartAt())
                || !now.isBefore(project.getFundingEndAt())) {
            throw new CustomException(ParticipationErrorCode.BOARDING_UNAVAILABLE);
        }
        return false;
    }
}
