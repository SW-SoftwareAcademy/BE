package com.jogakbo.domain.survey.service;

import com.jogakbo.domain.survey.dto.SurveyImage;
import com.jogakbo.domain.file.service.ProfileFileService;
import com.jogakbo.domain.project.service.ProjectShippingPolicies;
import com.jogakbo.domain.project.service.ProjectStudioAccess;
import com.jogakbo.domain.survey.dto.SurveyStudio;
import com.jogakbo.domain.survey.entity.Survey;
import com.jogakbo.domain.survey.repository.SurveyRepository;
import com.jogakbo.domain.survey.repository.SurveyResponseRepository;
import com.jogakbo.global.common.PageResponse;
import com.jogakbo.global.exception.BaseErrorCode;
import com.jogakbo.global.exception.CustomException;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigInteger;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class SurveyStudioService {
    private final ProjectStudioAccess access;
    private final SurveyRepository surveys;
    private final SurveyResponseRepository responses;
    private final ProjectShippingPolicies shipping;
    private final SurveyResultNotifications notifications;
    private final ProfileFileService files;
    private final jakarta.persistence.EntityManager em;

    @Transactional(readOnly = true)
    public SurveyStudio.Detail detail(Long memberId, Long surveyId) {
        Survey survey = owned(memberId, surveyId);
        var totals = responses.totalsByCountry(surveyId);
        var summary = SurveyService.summary(survey, totals);
        var shippingCountries = shipping.configuredShippingCountries();
        var countries = totals.stream().map(total -> new SurveyStudio.Country(total.getCountryCode(),
                total.getRespondentCount(), total.getQuantity(), shippingCountries.contains(total.getCountryCode()))).toList();
        boolean closed = survey.isClosed(LocalDateTime.now());
        var actions = survey.getStatus() != Survey.Status.OPEN ? List.<SurveyStudio.Action>of() : closed
                ? List.of(SurveyStudio.Action.OPEN_PROJECT, SurveyStudio.Action.CANCEL) : List.of(SurveyStudio.Action.CLOSE_EARLY);
        var amount = BigInteger.valueOf(summary.requestedQuantity()).multiply(BigInteger.valueOf(summary.estimatedUnitPrice()));
        return new SurveyStudio.Detail(surveyId, survey.getStatus(), survey.getVersion(), survey.getDeadline().toLocalDate(),
                closed, survey.getGoodsType(), SurveyImage.of(survey, files), summary.respondentCount(), summary.requestedQuantity(), survey.getGoalAmount(), countries, amount, actions, survey.getEarlyClosedAt());
    }

    @Transactional(readOnly = true)
    public PageResponse<SurveyStudio.Respondent> respondents(Long memberId, Long surveyId, Pageable page) {
        owned(memberId, surveyId);
        return PageResponse.from(responses.findAllBySurveyIdOrderByRespondedAtDescIdDesc(surveyId, page).map(response ->
                new SurveyStudio.Respondent(response.getMember().getId(), response.getMember().getNickname(),
                        response.getCountryCode(), response.getQuantity(), response.getRespondedAt())));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SurveyStudio.Cancelled cancel(Long memberId, Long surveyId, SurveyStudio.CancelRequest request) {
        Long artistId = access.artist(memberId, true).getId();
        Survey survey = surveys.findLockedByIdAndArtistId(surveyId, artistId)
                .orElseThrow(() -> new CustomException(Error.NOT_FOUND));
        String message = request.artistMessage() == null ? null : request.artistMessage().strip();
        if (message != null && message.isEmpty()) message = null;
        if (survey.getStatus() == Survey.Status.CANCELLED && survey.getVersion() - 1 == request.expectedVersion()
                && Objects.equals(survey.getArtistMessage(), message)) {
            return cancelled(survey);
        }
        if (survey.getStatus() != Survey.Status.OPEN || survey.getVersion() != request.expectedVersion()
                || !survey.isClosed(LocalDateTime.now())) {
            throw new CustomException(Error.CONFLICT);
        }
        survey.cancel(message, notifications.surveyCancelled(survey));
        return cancelled(survey);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SurveyStudio.EarlyClosed closeEarly(Long memberId, Long surveyId, SurveyStudio.CloseRequest request) {
        Long artistId=access.artist(memberId,true).getId();
        Survey survey=surveys.findLockedByIdAndArtistId(surveyId,artistId).orElseThrow(()->new CustomException(Error.NOT_FOUND));
        if(survey.getStatus()!=Survey.Status.OPEN)throw new CustomException(Error.CONFLICT);
        boolean replay=survey.getEarlyClosedAt()!=null && survey.getVersion()==request.expectedVersion()+1;
        if(!replay && survey.getVersion()!=request.expectedVersion())throw new CustomException(Error.CONFLICT);
        if(!survey.isClosed(LocalDateTime.now())) {
            survey.closeEarly(LocalDateTime.now());
            em.flush();
        }
        var summary=SurveyService.summary(survey,responses.totalsByCountry(surveyId));
        return new SurveyStudio.EarlyClosed(surveyId,survey.getStatus(),survey.getDeadline(),survey.getEarlyClosedAt(),
                survey.getVersion(),summary.respondentCount(),summary.requestedQuantity());
    }

    private Survey owned(Long memberId, Long surveyId) {
        Long artistId = access.artist(memberId, false).getId();
        return surveys.findByIdAndArtistId(surveyId, artistId).orElseThrow(() -> new CustomException(Error.NOT_FOUND));
    }

    private static SurveyStudio.Cancelled cancelled(Survey survey) {
        return new SurveyStudio.Cancelled(survey.getId(), survey.getStatus(), survey.getCancellationNotifiedCount());
    }

    @Getter
    @RequiredArgsConstructor
    private enum Error implements BaseErrorCode {
        NOT_FOUND(HttpStatus.NOT_FOUND, "SURVEY404_50", "대상을 찾을 수 없습니다."),
        CONFLICT(HttpStatus.CONFLICT, "SURVEY409_51", "상태·버전이 바뀌었거나 현재 처리할 수 없습니다.");

        private final HttpStatus httpStatus;
        private final String code;
        private final String message;
    }
}
