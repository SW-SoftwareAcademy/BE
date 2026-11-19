package com.jogakbo.domain.project.service;

import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.repository.ArtistFollowRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberType;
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
import com.jogakbo.domain.project.entity.ProjectLike;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.domain.project.repository.ProjectCountryRepository;
import com.jogakbo.domain.project.repository.ProjectInquiryRepository;
import com.jogakbo.domain.project.repository.ProjectLikeRepository;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.global.common.PageResponse;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProjectQueryService {
    private final ProjectRepository projects;
    private final ProjectCountryRepository projectCountries;
    private final MemberRepository members;
    private final ArtistFollowRepository artistFollows;
    private final ProjectLikeRepository likes;
    private final ProjectInquiryRepository inquiries;
    private final ParticipationRepository tickets;
    private final ParticipationPaymentRepository payments;

    public PageResponse<ProjectListItem> list(Long memberId, ProjectListRequest request) {
        String countryCode = request.countryCode();
        if (countryCode == null) {
            countryCode = fan(memberId).map(Member::getCountryCode).orElse(null);
        }
        Page<Project> projectsPage = projects.findPublicProjects(request.statuses(), countryCode, request.pageable());
        List<Long> projectIds = projectsPage.getContent().stream().map(Project::getId).toList();
        Map<Long, Long> participants = projectIds.isEmpty() ? Map.of()
                : projectCountries.findParticipantTotals(projectIds).stream().collect(Collectors.toMap(
                        ProjectCountryRepository.ParticipantTotal::getProjectId,
                        ProjectCountryRepository.ParticipantTotal::getParticipantCount));
        Map<Long, Long> paidCounts = projectIds.isEmpty() ? Map.of()
                : payments.countInProjects(projectIds, ParticipationPayment.Status.PAID).stream().collect(Collectors.toMap(
                        ParticipationPaymentRepository.ProjectPaymentCount::getProjectId,
                        ParticipationPaymentRepository.ProjectPaymentCount::getPaidCount));
        return PageResponse.from(projectsPage.map(project -> ProjectListItem.from(project,
                participants.getOrDefault(project.getId(), 0L), paidCounts.getOrDefault(project.getId(), 0L))));
    }

    public ProjectDetailResponse detail(Long memberId, long projectId) {
        Project project = projects.findByIdAndStatusIn(projectId, Arrays.asList(ProjectStatus.values()))
                .orElseThrow(() -> new CustomException(ProjectErrorCode.PROJECT_NOT_FOUND));
        if (project.getStatus() == ProjectStatus.TAKEN_DOWN) {
            return ProjectDetailResponse.takenDown(project);
        }

        Optional<Member> viewer = fan(memberId);
        String countryCode = viewer.map(Member::getCountryCode).orElse(null);
        List<ProjectCountry> countries = projectCountries.findAllByProjectIdOrderByCountryCode(projectId);
        List<ProjectDetailResponse.ShippingCountry> shippingCountries = countries.stream()
                .map(country -> new ProjectDetailResponse.ShippingCountry(country.getCountryCode(),
                        country.getParticipantCount(), country.getQuantity(), country.getFeePerUnit(),
                        country.getCountryCode().equals(countryCode)))
                .toList();
        var shipping = new ProjectDetailResponse.Shipping(
                countryCode == null || shippingCountries.stream().anyMatch(ProjectDetailResponse.ShippingCountry::isMyCountry),
                project.isDutiesIncluded(), shippingCountries);

        long participants = countries.stream().mapToLong(ProjectCountry::getParticipantCount).sum();
        var recruitment = new ProjectDetailResponse.Recruitment(project.getGoalQuantity(), project.getCurrentQuantity(),
                participants, project.getFundingEndAt(), project.getFundedAmount(),
                project.getGoalAmount(), project.getAchievementRate());
        var schedule = new ProjectDetailResponse.Schedule(project.getFundingStartAt().toLocalDate(),
                project.getFundingEndAt().toLocalDate(),
                Optional.ofNullable(project.getPaymentOpenedAt()).map(LocalDateTime::toLocalDate).orElse(null),
                project.getExpectedShippingDate());
        var goodsInfo = new ProjectDetailResponse.GoodsInfo(project.getGoodsSummary(), project.getGoodsSize(),
                project.getGoodsMaterial(), project.getGoodsComposition());

        boolean inPayment = project.getStatus() == ProjectStatus.PAYMENT;
        ProjectDetailResponse.PaymentProgress payment = inPayment
                ? new ProjectDetailResponse.PaymentProgress(participants,
                        payments.countInProject(projectId, ParticipationPayment.Status.PAID), project.getPaymentDeadline(),
                        payments.findPaidTotal(projectId).getPaidAmount(), project.getPaymentCompletedAt())
                : null;
        Long waitingCount = inPayment ? tickets.countByProjectIdAndStatus(projectId, ParticipationStatus.WAITING) : null;
        var myParticipation = viewer.flatMap(member -> tickets.findFirstByMemberIdAndProjectIdAndStatusInOrderByIdDesc(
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
        return new ProjectDetailResponse(projectId, project.getTitle(), project.getStatus(), artistSummary,
                project.getImageUrls(), project.getUnitPrice(), project.getPriceTiers(), recruitment, schedule, shipping,
                goodsInfo, project.getMaxQuantityPerPerson(), project.getKStory(), project.getLikeCount(),
                liked, inquiries.countByProjectId(projectId), payment, waitingCount, myParticipation, failure);
    }

    private Optional<Member> fan(Long memberId) {
        if (memberId == null) {
            return Optional.empty();
        }
        return members.findById(memberId)
                .filter(member -> member.getRole() == MemberRole.USER && member.getMemberType() == MemberType.FAN);
    }
}
