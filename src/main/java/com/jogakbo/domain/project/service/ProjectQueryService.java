package com.jogakbo.domain.project.service;

import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.repository.ArtistFollowRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.repository.ParticipationPaymentRepository;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.project.dto.request.ProjectListRequest;
import com.jogakbo.domain.project.dto.response.ProjectDetailResponse;
import com.jogakbo.domain.project.dto.response.ProjectListItem;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectCountry;
import com.jogakbo.domain.project.entity.ProjectDisplayState;
import com.jogakbo.domain.project.entity.ProjectLike;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.domain.project.repository.ProjectCountryRepository;
import com.jogakbo.domain.project.repository.ProjectInquiryRepository;
import com.jogakbo.domain.project.repository.ProjectLikeRepository;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.domain.survey.entity.Survey;
import com.jogakbo.domain.report.entity.ModerationRefundWork;
import com.jogakbo.domain.report.repository.ModerationRefundWorkRepository;
import com.jogakbo.domain.survey.repository.SurveyRepository;
import com.jogakbo.domain.survey.repository.SurveyResponseRepository;
import com.jogakbo.global.common.ExchangeRates;
import com.jogakbo.global.common.ExchangeRates.DisplayQuote;
import com.jogakbo.global.common.PageResponse;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProjectQueryService {
    private final ProjectRepository projects;
    private final SurveyRepository surveys;
    private final SurveyResponseRepository surveyResponses;
    private final ProjectCountryRepository projectCountries;
    private final MemberRepository members;
    private final ArtistFollowRepository artistFollows;
    private final ProjectLikeRepository likes;
    private final ProjectInquiryRepository inquiries;
    private final ParticipationRepository tickets;
    private final ParticipationPaymentRepository payments;
    private final ExchangeRates exchangeRates;
    private final ModerationRefundWorkRepository moderationRefunds;
    private final com.jogakbo.domain.project.repository.ProjectShareRepository shares;

    public PageResponse<ProjectListItem> list(Long memberId, ProjectListRequest request) {
        Optional<Member> viewer = fan(memberId);
        var quote = exchangeRates.displayQuote(viewer.map(Member::getDisplayCurrency).orElse("KRW"));
        String countryCode = request.countryCode();
        if (countryCode == null) {
            countryCode = viewer.map(Member::getCountryCode).orElse(null);
        }
        if ("ALL".equals(request.status()) || "SURVEY".equals(request.status())) {
            var feed = projects.findPublicFeed("ALL".equals(request.status()), countryCode, LocalDateTime.now(), request.sort(), request.keyword(), request.pageable());
            var projectIds = feed.stream().filter(row -> !row.isSurvey()).map(ProjectRepository.FeedRow::getId).toList();
            var surveyIds = feed.stream().filter(ProjectRepository.FeedRow::isSurvey).map(ProjectRepository.FeedRow::getId).toList();
            var projectCards = cards(viewer, projectIds.isEmpty() ? List.of() : projects.findAllByIdIn(projectIds), quote);
            Map<Long, Survey> surveyRows = surveyIds.isEmpty() ? Map.of() : surveys.findAllByIdIn(surveyIds).stream()
                    .collect(Collectors.toMap(Survey::getId, Function.identity()));
            Map<Long, SurveyResponseRepository.SurveyTotal> surveyTotals = surveyIds.isEmpty() ? Map.of()
                    : surveyResponses.totalsBySurvey(surveyIds).stream().collect(Collectors.toMap(
                            SurveyResponseRepository.SurveyTotal::getSurveyId, Function.identity()));
            var content = feed.stream().map(row -> row.isSurvey()
                    ? surveyCard(surveyRows.get(row.getId()), surveyTotals.get(row.getId()), quote)
                    : projectCards.get(row.getId())).toList();
            return PageResponse.from(new PageImpl<>(content, request.pageable(), feed.getTotalElements()));
        }
        Page<Project> projectsPage = projects.findPublicProjects(request.status(), countryCode, request.sort(), request.keyword(), LocalDateTime.now(), request.pageable());
        var cards = cards(viewer, projectsPage.getContent(), quote);
        return PageResponse.from(projectsPage.map(project -> cards.get(project.getId())));
    }

    private static ProjectListItem surveyCard(Survey survey, SurveyResponseRepository.SurveyTotal total, DisplayQuote quote) {
        return ProjectListItem.from(survey, total == null ? 0 : total.getRespondentCount(),
                total == null ? 0 : total.getRequestedQuantity(), quote);
    }

    private Map<Long, ProjectListItem> cards(Optional<Member> viewer, List<Project> rows, DisplayQuote quote) {
        if (rows.isEmpty()) return Map.of();
        List<Long> projectIds = rows.stream().map(Project::getId).toList();
        Map<Long, Long> participants = projectCountries.findParticipantTotals(projectIds).stream().collect(Collectors.toMap(
                        ProjectCountryRepository.ParticipantTotal::getProjectId,
                        ProjectCountryRepository.ParticipantTotal::getParticipantCount));
        Map<Long, Long> paidCounts = payments.countInProjects(projectIds, ParticipationPayment.Status.PAID).stream().collect(Collectors.toMap(
                        ParticipationPaymentRepository.ProjectPaymentCount::getProjectId,
                        ParticipationPaymentRepository.ProjectPaymentCount::getPaidCount));
        Set<Long> viewerPaid = viewer.isEmpty() ? Set.of()
                : payments.findPaidProjectIds(viewer.get().getId(), projectIds);
        return rows.stream().collect(Collectors.toMap(Project::getId, project -> ProjectListItem.from(project,
                participants.getOrDefault(project.getId(), 0L), paidCounts.getOrDefault(project.getId(), 0L),
                viewerPaid.contains(project.getId()), quote)));
    }

    public ProjectDetailResponse detail(Long memberId, long projectId) {
        Project project = projects.findByIdAndStatusIn(projectId, Arrays.asList(ProjectStatus.values()))
                .orElseThrow(() -> new CustomException(ProjectErrorCode.PROJECT_NOT_FOUND));
        if (project.getStatus() == ProjectStatus.TAKEN_DOWN) {
            String refundStatus = moderationRefunds.findByProjectId(projectId).map(ModerationRefundWork::getStatus).orElse(null);
            if (fan(memberId).isPresent() && payments.countShippedPaidTickets(projectId, memberId) > 0
                    && payments.countUnshippedPaidTickets(projectId, memberId) == 0) refundStatus = "NO_REFUND";
            return ProjectDetailResponse.takenDown(project, refundStatus);
        }

        Optional<Member> viewer = fan(memberId);
        var quote = exchangeRates.displayQuote(viewer.map(Member::getDisplayCurrency).orElse("KRW"));
        String countryCode = viewer.map(Member::getCountryCode).orElse(null);
        List<ProjectCountry> countries = projectCountries.findAllByProjectIdOrderByCountryCode(projectId);
        List<ProjectDetailResponse.ShippingCountry> shippingCountries = countries.stream()
                .map(country -> new ProjectDetailResponse.ShippingCountry(country.getCountryCode(),
                        country.getParticipantCount(), country.getQuantity(), country.getFeePerUnit(),
                        country.getCountryCode().equals(countryCode), quote.price(country.getFeePerUnit())))
                .toList();
        var shipping = new ProjectDetailResponse.Shipping(
                countryCode == null || shippingCountries.stream().anyMatch(ProjectDetailResponse.ShippingCountry::isMyCountry),
                project.isDutiesIncluded(), shippingCountries);

        long participants = countries.stream().mapToLong(ProjectCountry::getParticipantCount).sum();
        var recruitment = new ProjectDetailResponse.Recruitment(project.getGoalQuantity(), project.getCurrentQuantity(),
                participants, project.getFundingEndAt(), project.getFundedAmount(),
                project.getGoalAmount(), project.getAchievementRate(),
                quote.price(project.getFundedAmount()), quote.price(project.getGoalAmount()));
        var schedule = new ProjectDetailResponse.Schedule(project.getFundingStartAt().toLocalDate(),
                project.getFundingEndAt().toLocalDate(),
                Optional.ofNullable(project.getPaymentOpenedAt()).map(LocalDateTime::toLocalDate).orElse(null),
                project.getExpectedShippingDate());
        var goodsInfo = new ProjectDetailResponse.GoodsInfo(project.getGoodsSummary(), project.getGoodsSize(),
                project.getGoodsMaterial(), project.getGoodsComposition());

        boolean viewerPaid = viewer.isPresent() && !payments.findPaidProjectIds(memberId, List.of(projectId)).isEmpty();
        var stage = ProjectDisplayState.forViewer(project, viewerPaid);
        boolean inPayment = stage == ProjectDisplayState.PAYMENT;
        ProjectDetailResponse.PaymentProgress payment = null;
        if (inPayment || stage == ProjectDisplayState.PAYMENT_COMPLETE) {
            long paidAmount = payments.findPaidTotal(projectId).getPaidAmount();
            payment = new ProjectDetailResponse.PaymentProgress(participants,
                    payments.countInProject(projectId, ParticipationPayment.Status.PAID), project.getPaymentDeadline(),
                    paidAmount, project.getPaymentCompletedAt(), quote.price(paidAmount));
        }
        Long waitingCount = inPayment ? tickets.countByProjectIdAndStatus(projectId, ParticipationStatus.WAITING) : null;
        var myParticipation = viewer.filter(ignored -> project.getFailureDecisionPendingAt() == null).flatMap(member -> tickets.findFirstByMemberIdAndProjectIdAndStatusInOrderByIdDesc(
                        member.getId(), projectId, ParticipationStatus.ACTIVE))
                .map(ticket -> new ProjectDetailResponse.Participation(ticket.getId(), ticket.getType().name(),
                        ticket.visibleBoardingNumber(), ticket.visibleWaitingNumber(), ticket.getQuantity(),
                        ticket.getStatus().name())).orElse(null);
        ProjectDetailResponse.Failure failure = project.getStatus() == ProjectStatus.FAILED
                ? new ProjectDetailResponse.Failure(project.getFailureReason(), project.getCurrentQuantity(),
                        project.getGoalQuantity(), null, participants, null) : null;

        Artist artist = project.getArtist();
        boolean following = viewer.isPresent()
                && artistFollows.findByMemberIdAndArtistId(viewer.get().getId(), artist.getId()).isPresent();
        var artistSummary = new ProjectDetailResponse.ArtistSummary(artist.getId(), artist.getArtistName(),
                artist.isVerified(), artist.getProfileImageUrl(), following);
        boolean liked = viewer.isPresent() && likes.existsByMemberIdAndTargetTypeAndTargetId(
                viewer.get().getId(), ProjectLike.TARGET_TYPE, projectId);
        return new ProjectDetailResponse(projectId, project.getTitle(), stage, artistSummary,
                project.getImageUrls(), project.getUnitPrice(), project.getPriceTiers(), recruitment, schedule, shipping,
                goodsInfo, project.getMaxQuantityPerPerson(), project.getKStory(), project.getLikeCount(),
                liked, inquiries.countByProjectId(projectId), payment, waitingCount, myParticipation, failure,
                quote.price(project.getUnitPrice()), project.getPriceTiers().stream()
                .map(tier -> new ProjectDetailResponse.DisplayPriceTier(tier.fromQuantity(), quote.price(tier.unitPrice())))
                .toList(), null, shares.countByProjectId(projectId));
    }

    private Optional<Member> fan(Long memberId) {
        if (memberId == null) {
            return Optional.empty();
        }
        return members.findById(memberId)
                .filter(member -> member.getRole() == MemberRole.USER && member.getStatus() == com.jogakbo.domain.member.entity.MemberStatus.ACTIVE);
    }
}
