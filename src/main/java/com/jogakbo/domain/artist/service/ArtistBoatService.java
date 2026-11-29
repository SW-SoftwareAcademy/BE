package com.jogakbo.domain.artist.service;

import com.jogakbo.domain.artist.dto.request.ArtistBoatRequest;
import com.jogakbo.domain.artist.dto.response.ArtistBoatItem;
import com.jogakbo.domain.artist.dto.response.ArtistBoatItem.*;
import com.jogakbo.domain.artist.exception.ArtistErrorCode;
import com.jogakbo.domain.artist.repository.ArtistBoatRepository;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.repository.ProjectCountryRepository;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.domain.survey.entity.Survey;
import com.jogakbo.domain.survey.repository.SurveyRepository;
import com.jogakbo.domain.survey.repository.SurveyResponseRepository;
import com.jogakbo.global.common.ExchangeRates;
import com.jogakbo.global.common.ExchangeRates.DisplayQuote;
import com.jogakbo.global.common.PageResponse;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ArtistBoatService {
    private final ArtistRepository artists;
    private final ArtistBoatRepository boats;
    private final ProjectRepository projects;
    private final SurveyRepository surveys;
    private final SurveyResponseRepository responses;
    private final ProjectCountryRepository countries;
    private final ParticipationRepository participations;
    private final MemberRepository members;
    private final ExchangeRates rates;

    public PageResponse<ArtistBoatItem> list(Long memberId, long artistId, ArtistBoatRequest request) {
        artists.findPublicById(artistId).orElseThrow(() -> new CustomException(ArtistErrorCode.ARTIST_NOT_FOUND));
        var viewer = memberId == null ? java.util.Optional.<Member>empty() : members.findById(memberId)
                .filter(m -> m.getRole() == MemberRole.USER && m.getMemberType() == MemberType.FAN
                        && m.getStatus() == MemberStatus.ACTIVE);
        Long fanId = viewer.map(Member::getId).orElse(null);
        DisplayQuote quote = rates.displayQuote(viewer.map(Member::getDisplayCurrency).orElse("KRW"));
        var page = boats.findBoats(artistId, request.status().name(), LocalDateTime.now(), request.pageable());
        var projectIds = page.stream().filter(row -> !row.isSurvey()).map(ProjectRepository.FeedRow::getId).toList();
        var surveyIds = page.stream().filter(ProjectRepository.FeedRow::isSurvey).map(ProjectRepository.FeedRow::getId).toList();
        Map<Long, ArtistBoatItem> projectCards = projects(projectIds, fanId, quote);
        Map<Long, ArtistBoatItem> surveyCards = surveys(surveyIds, fanId, quote);
        return PageResponse.from(page.map(row -> row.isSurvey() ? surveyCards.get(row.getId()) : projectCards.get(row.getId())));
    }

    private Map<Long, ArtistBoatItem> projects(List<Long> ids, Long fanId, DisplayQuote quote) {
        if (ids.isEmpty()) return Map.of();
        var countryRows = countries.findAllByProjectIdIn(ids);
        var destinations = countryRows.stream().collect(Collectors.groupingBy(
                com.jogakbo.domain.project.entity.ProjectCountry::getProjectId,
                Collectors.mapping(com.jogakbo.domain.project.entity.ProjectCountry::getCountryCode, Collectors.toList())));
        var lastShippedAt = countryRows.stream().filter(country -> country.getShippedAt() != null).collect(Collectors.toMap(
                com.jogakbo.domain.project.entity.ProjectCountry::getProjectId,
                com.jogakbo.domain.project.entity.ProjectCountry::getShippedAt, (first, second) -> first.isAfter(second) ? first : second));
        Collection<ParticipationStatus> ownStatuses = Set.of(ParticipationStatus.BOARDING, ParticipationStatus.WAITING,
                ParticipationStatus.PAYMENT_PENDING, ParticipationStatus.DEPARTURE_PENDING,
                ParticipationStatus.PRODUCTION, ParticipationStatus.SHIPPED, ParticipationStatus.RECEIVED);
        var own = fanId == null ? Map.<Long, Participation>of()
                : participations.findAllByMemberIdAndProjectIdInAndStatusInOrderByIdDesc(fanId, ids, ownStatuses).stream()
                .collect(Collectors.toMap(t -> t.getProject().getId(), Function.identity(), (first, next) -> first));
        return projects.findAllByIdIn(ids).stream().collect(Collectors.toMap(Project::getId, p -> {
            var ticket = own.get(p.getId());
            var mine = ticket == null || p.getFailureDecisionPendingAt() != null ? null
                    : new MyParticipation(ticket.getId(), ticket.visibleBoardingNumber(), ticket.visibleWaitingNumber(), ticket.getStatus());
            return new ProjectBoat("PROJECT", p.getId(), p.getTitle(), thumbnail(p.getImageUrls()), p.getStatus(),
                    p.getFundingEndAt().toLocalDate(), p.getUnitPrice(), p.getGoalQuantity(), p.getCurrentQuantity(),
                    destinations.getOrDefault(p.getId(), List.of()).stream().sorted().toList(), mine,
                    quote.price(p.getUnitPrice()), p.getGoalAmount(), p.getFundedAmount(), p.getAchievementRate(),
                    quote.price(p.getGoalAmount()), quote.price(p.getFundedAmount()), p.getDepartedAt(),
                    lastShippedAt.get(p.getId()));
        }));
    }

    private Map<Long, ArtistBoatItem> surveys(List<Long> ids, Long fanId, DisplayQuote quote) {
        if (ids.isEmpty()) return Map.of();
        var totals = responses.totalsBySurvey(ids).stream().collect(Collectors.toMap(
                SurveyResponseRepository.SurveyTotal::getSurveyId, Function.identity()));
        var own = fanId == null ? Map.<Long, Integer>of()
                : responses.findAllByMemberIdAndSurveyIdIn(fanId, ids).stream().collect(Collectors.toMap(
                        r -> r.getSurvey().getId(), r -> r.getQuantity()));
        return surveys.findAllByIdIn(ids).stream().collect(Collectors.toMap(Survey::getId, s -> {
            var total = totals.get(s.getId());
            long quantity = total == null ? 0 : total.getRequestedQuantity();
            int price = s.estimatedUnitPrice(quantity);
            return new SurveyBoat("SURVEY", s.getId(), s.getTitle(), s.getDescription(), thumbnail(s.getImageUrls()),
                    s.getDeadline().toLocalDate(), total == null ? 0 : total.getRespondentCount(), quantity,
                    price, s.getPriceTiers(), own.get(s.getId()), quote.price(price), s.getPriceTiers().stream()
                    .map(tier -> new DisplayPriceTier(tier.minQuantity(), quote.price(tier.unitPrice()))).toList());
        }));
    }

    private static String thumbnail(List<String> images) {
        return images.isEmpty() ? null : images.getFirst();
    }
}
