package com.jogakbo.domain.project.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.entity.PaymentMethodType;
import com.jogakbo.domain.participation.repository.ParticipationPaymentRepository;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.project.dto.request.ProjectRegistration;
import com.jogakbo.domain.project.dto.response.StudioProjectResponse;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectCountry;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.repository.ProjectCountryRepository;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.global.common.PageInfo;
import com.jogakbo.global.common.PageResponse;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProjectStudioQuery {
    public enum State { ALL, SURVEY, RECRUITING, PAYMENT, PAYMENT_COMPLETE, PRODUCTION, ENDED }
    public enum PaymentFilter { ALL, PENDING, PAID }
    private static final Set<ProjectStatus> ENDED = EnumSet.of(ProjectStatus.SHIPPED, ProjectStatus.FAILED, ProjectStatus.TAKEN_DOWN);
    private final ProjectStudioAccess access;
    private final MemberAccess members;
    private final ProjectRepository projects;
    private final ProjectCountryRepository countries;
    private final ParticipationRepository tickets;
    private final ParticipationPaymentRepository payments;

    public StudioProjectResponse.Search ownList(Long memberId, String keyword, State state,
                                                ProjectRegistration.GoodsType goodsType, String sort, Pageable page) {
        Long artistId = access.artist(memberId, false).getId();
        if (!"LATEST".equals(sort)) throw new InvalidInputException("sort: LATEST만 지원합니다.");
        return search(artistId, keyword, state, goodsType, false, page);
    }

    public StudioProjectResponse.Search adminList(Long memberId, String keyword, State state, boolean attention, Pageable page) {
        members.findAdmin(memberId);
        return search(null, keyword, state, null, attention, page);
    }

    public StudioProjectResponse.Detail ownDetail(Long memberId, Long projectId) {
        return detail(owned(memberId, projectId), false);
    }

    public StudioProjectResponse.Detail adminDetail(Long memberId, Long projectId) {
        members.findAdmin(memberId);
        return detail(projects.findById(projectId).orElseThrow(ProjectStudioAccess::notFound), true);
    }

    public PageResponse<StudioProjectResponse.Participant> participants(Long memberId, Long projectId,
                                                                       PaymentFilter filter, Pageable page) {
        owned(memberId, projectId);
        return people(projectId, filter, page);
    }

    private Project owned(Long memberId, Long projectId) {
        Long artistId = access.artist(memberId, false).getId();
        return projects.findByIdAndArtistId(projectId, artistId).orElseThrow(ProjectStudioAccess::notFound);
    }

    private StudioProjectResponse.Search search(Long artistId, String keyword, State state,
                                                ProjectRegistration.GoodsType goodsType, boolean attention, Pageable page) {
        boolean admin = artistId == null;
        String term = keyword.strip().toLowerCase(Locale.ROOT);
        Specification<Project> base = (root, query, cb) -> {
            var predicate = admin ? cb.conjunction() : cb.equal(root.get("artist").get("id"), artistId);
            if (goodsType != null) predicate = cb.and(predicate, cb.equal(root.get("goodsType"), goodsType.name()));
            if (term.isEmpty()) return predicate;
            var title = cb.gt(cb.locate(cb.lower(root.get("title")), term), 0);
            var match = admin ? cb.or(title, cb.gt(cb.locate(cb.lower(root.get("artist").get("artistName")), term), 0)) : title;
            return cb.and(predicate, match);
        };
        LocalDate today = LocalDate.now();
        var legacyRisks = admin ? legacyPaymentRisks(base) : Set.<Long>of();
        var attentionSpec = attention(today, legacyRisks);
        var filter = base.and(stateFilter(state));
        if (attention) filter = filter.and(attentionSpec);
        var rows = projects.findAll(filter, PageRequest.of(page.getPageNumber(), page.getPageSize(),
                Sort.by(Sort.Direction.DESC, "createdAt", "id")));
        var ids = rows.stream().map(Project::getId).toList();
        var counts = ids.isEmpty() ? Map.<Long, List<ProjectCountry>>of() : countries.findAllByProjectIdIn(ids).stream()
                .collect(Collectors.groupingBy(ProjectCountry::getProjectId));
        var paid = paidByProject(ids);
        var pendingShipments = ids.isEmpty() ? Set.<Long>of() : tickets.findProjectIdsWithPendingPaidShipments(ids);
        var list = rows.stream().map(project -> {
            var destinations = counts.getOrDefault(project.getId(), List.of());
            var payment = paid.get(project.getId());
            return new StudioProjectResponse.Item("PROJECT", project.getId(), project.getTitle(), project.getGoodsType(),
                    project.getStatus(), display(project).name(), project.getFundedAmount(), project.getGoalAmount(),
                    destinations.stream().mapToLong(ProjectCountry::getParticipantCount).sum(),
                    payment == null ? 0 : payment.getPaidCount(), project.getPaymentDeadline(),
                    pendingShipments.contains(project.getId()), thumbnail(project),
                    admin ? project.getArtist().getId() : null, admin ? project.getArtist().getArtistName() : null,
                    admin ? project.getAchievementRate() : null, admin ? project.getExpectedShippingDate() : null,
                    admin ? reasons(project, paidAmount(payment), today) : null);
        }).toList();
        Map<String, Long> tabs = null;
        if (admin) {
            tabs = new LinkedHashMap<>();
            for (State tab : State.values()) tabs.put(tab.name(), projects.count(base.and(stateFilter(tab))));
            tabs.put("ATTENTION", projects.count(base.and(attentionSpec)));
        }
        return new StudioProjectResponse.Search(list, PageInfo.from(rows), tabs);
    }

    private Set<Long> legacyPaymentRisks(Specification<Project> base) {
        var legacyProjects = projects.findAll(base.and(stateFilter(State.PAYMENT))
                .and((root, query, cb) -> cb.isNull(root.get("goalAmount"))));
        var paid = paidByProject(legacyProjects.stream().map(Project::getId).toList());
        return legacyProjects.stream()
                .filter(project -> paidAmount(paid.get(project.getId())) < project.getGoalAmount())
                .map(Project::getId)
                .collect(Collectors.toSet());
    }

    private Map<Long, ParticipationPaymentRepository.ProjectPaymentCount> paidByProject(List<Long> projectIds) {
        if (projectIds.isEmpty()) return Map.of();
        return payments.countInProjects(projectIds, ParticipationPayment.Status.PAID).stream()
                .collect(Collectors.toMap(ParticipationPaymentRepository.ProjectPaymentCount::getProjectId, Function.identity()));
    }

    private static long paidAmount(ParticipationPaymentRepository.ProjectPaymentCount payment) {
        return payment == null ? 0 : payment.getPaidAmount();
    }

    private StudioProjectResponse.Detail detail(Project project, boolean admin) {
        Long id = project.getId();
        var destinations = countries.findAllByProjectIdOrderByCountryCode(id);
        var paid = payments.findPaidTotal(id);
        var pending = people(id, PaymentFilter.PENDING, PageRequest.of(0, 20));
        var stage = new StudioProjectResponse.Production(project.getProductionStartedAt(), project.getSampleCompletedAt(),
                project.getStatus() == ProjectStatus.PRODUCTION && project.getSampleCompletedAt() != null);
        var totals = admin ? payments.findStudioPaidTotals(id).stream().collect(Collectors.toMap(
                ParticipationPaymentRepository.MethodTotal::getMethod, ParticipationPaymentRepository.MethodTotal::getTotal)) : Map.<PaymentMethodType, Long>of();
        var action = new ArrayList<String>();
        if (!admin && (project.getStatus() == ProjectStatus.PRODUCTION || display(project) == State.PAYMENT_COMPLETE)) {
            action.add("CREATE_POST");
            if (project.getStatus() == ProjectStatus.PRODUCTION) {
                action.add(stage.canShip() ? "SHIP_COUNTRY" : "COMPLETE_SAMPLE");
            }
        }
        return new StudioProjectResponse.Detail(id, project.getStatus(), project.getVersion(), project.getTitle(),
                project.getUnitPrice(), project.getGoalAmount(), project.getCurrentQuantity(),
                destinations.stream().mapToLong(ProjectCountry::getParticipantCount).sum(),
                payments.countInProject(id, ParticipationPayment.Status.PAID), pending.pageInfo().totalElements(),
                tickets.countByProjectIdAndStatus(id, ParticipationStatus.WAITING), project.getPaymentDeadline(),
                project.getDepartedAt(), project.getExpectedShippingDate(), destinations.stream().map(country ->
                    new StudioProjectResponse.Country(country.getCountryCode(), country.getQuantity(), country.getParticipantCount(),
                        country.getShippedAt() == null ? "PENDING" : "SHIPPED", country.getCarrier(), country.getTrackingNumber(),
                        country.getTrackingUrl(), country.getShippedAt(), country.getFeePerUnit(), country.getSortedShippingTiers().stream()
                        .filter(tier -> tier.fromQuantity() > country.getQuantity() && tier.feePerUnit() < country.getFeePerUnit())
                        .findFirst().orElse(null))).toList(),
                List.copyOf(action), admin ? null : stage, thumbnail(project), project.getGoodsType(),
                project.getMaxQuantityPerPerson(), project.getFundedAmount(), project.getFundingEndAt(), project.getPriceTiers(),
                paid.getPaidQuantity(), new StudioProjectResponse.RecruitmentDecision("NONE", null),
                admin ? new StudioProjectResponse.Artist(project.getArtist().getId(), project.getArtist().getArtistName()) : null,
                admin ? reasons(project, paid.getPaidAmount(), LocalDate.now()) : null,
                admin ? new StudioProjectResponse.PaymentSummary(totals.getOrDefault(PaymentMethodType.CARD, 0L),
                        totals.getOrDefault(PaymentMethodType.USDC, 0L)) : null, admin ? pending : null, admin ? List.of() : null);
    }

    private PageResponse<StudioProjectResponse.Participant> people(Long projectId, PaymentFilter filter, Pageable page) {
        return PageResponse.from(tickets.findStudioParticipants(projectId, filter.name(), page)
                .map(item -> new StudioProjectResponse.Participant(item.getParticipationId(), item.getNickname(),
                        item.getCountryCode(), item.getQuantity(), item.getBoardedAt(), item.getType(), item.getStatus(),
                        item.getPaymentStatus())));
    }

    private static Specification<Project> stateFilter(State state) {
        return (root, query, cb) -> switch (state) {
            case ALL -> cb.conjunction();
            case SURVEY -> cb.disjunction();
            case RECRUITING -> cb.equal(root.get("status"), ProjectStatus.RECRUITING);
            case PAYMENT -> cb.and(cb.equal(root.get("status"), ProjectStatus.PAYMENT), cb.isNull(root.get("paymentCompletedAt")));
            case PAYMENT_COMPLETE -> cb.and(cb.equal(root.get("status"), ProjectStatus.PAYMENT), cb.isNotNull(root.get("paymentCompletedAt")));
            case PRODUCTION -> cb.equal(root.get("status"), ProjectStatus.PRODUCTION);
            case ENDED -> root.get("status").in(ENDED);
        };
    }

    private static State display(Project project) {
        return switch (project.getStatus()) {
            case RECRUITING -> State.RECRUITING;
            case PAYMENT -> project.getPaymentCompletedAt() == null ? State.PAYMENT : State.PAYMENT_COMPLETE;
            case PRODUCTION -> State.PRODUCTION;
            default -> State.ENDED;
        };
    }

    private static Specification<Project> attention(LocalDate today, Set<Long> legacyRisks) {
        return (root, query, cb) -> {
            var paid = query.subquery(Long.class);
            var payment = paid.from(ParticipationPayment.class);
            var ticket = paid.from(Participation.class);
            paid.select(cb.coalesce(cb.sumAsLong(payment.get("itemAmount")), 0L));
            paid.where(cb.equal(payment.get("participationId"), ticket.get("id")),
                    cb.equal(ticket.get("project").get("id"), root.get("id")),
                    cb.equal(payment.get("status"), ParticipationPayment.Status.PAID));
            var belowGoal = cb.lt(paid, root.get("goalAmount"));
            if (!legacyRisks.isEmpty()) belowGoal = cb.or(belowGoal, root.get("id").in(legacyRisks));
            return cb.or(cb.and(cb.equal(root.get("status"), ProjectStatus.PRODUCTION),
                            cb.lessThan(root.get("expectedShippingDate"), today)),
                    cb.and(cb.equal(root.get("status"), ProjectStatus.FAILED),
                            root.get("failureReason").in("GOAL_NOT_REACHED", "PAYMENT_INCOMPLETE")),
                    cb.and(cb.equal(root.get("status"), ProjectStatus.PAYMENT), cb.isNull(root.get("paymentCompletedAt")),
                            belowGoal));
        };
    }

    private static List<String> reasons(Project project, long paid, LocalDate today) {
        if (project.getStatus() == ProjectStatus.PRODUCTION && project.getExpectedShippingDate() != null
                && project.getExpectedShippingDate().isBefore(today)) return List.of("SHIPPING_DELAY");
        if (project.getStatus() == ProjectStatus.FAILED && "GOAL_NOT_REACHED".equals(project.getFailureReason())) {
            return List.of("GOAL_NOT_REACHED");
        }
        if (project.getStatus() == ProjectStatus.FAILED && "PAYMENT_INCOMPLETE".equals(project.getFailureReason())) {
            return List.of("PAYMENT_INCOMPLETE");
        }
        if (project.getStatus() == ProjectStatus.PAYMENT && project.getPaymentCompletedAt() == null
                && paid < project.getGoalAmount()) return List.of("PAYMENT_INCOMPLETE_RISK");
        return List.of();
    }

    private static String thumbnail(Project project) {
        return project.getImageUrls().isEmpty() ? null : project.getImageUrls().getFirst();
    }
}
