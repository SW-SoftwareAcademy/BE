package com.jogakbo.domain.survey.service;

import com.jogakbo.domain.translation.dto.TranslationView;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.auth.service.SecretTokens;
import com.jogakbo.domain.file.service.ProfileFileService;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.project.service.ProjectStudioAccess;
import com.jogakbo.domain.proposal.entity.GoodsProposal;
import com.jogakbo.domain.proposal.repository.GoodsProposalRepository;
import com.jogakbo.domain.proposal.service.ProposalPublication;
import com.jogakbo.domain.survey.dto.SurveyImage;
import com.jogakbo.domain.survey.dto.SurveyRegistration;
import com.jogakbo.domain.survey.dto.SurveyResponses;
import com.jogakbo.domain.survey.entity.Survey;
import com.jogakbo.domain.survey.entity.SurveyResponse;
import com.jogakbo.domain.survey.repository.SurveyRepository;
import com.jogakbo.domain.survey.repository.SurveyResponseRepository;
import com.jogakbo.domain.survey.repository.SurveyResponseRepository.CountryTotal;
import com.jogakbo.global.common.PageResponse;
import com.jogakbo.global.common.ExchangeRates;
import com.jogakbo.global.common.PriceDisplay;
import com.jogakbo.global.exception.BaseErrorCode;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SurveyService {
    private final ProjectStudioAccess access;
    private final SurveyRepository surveys;
    private final SurveyResponseRepository responses;
    private final MemberAccess memberAccess;
    private final MemberRepository members;
    private final ProfileFileService files;
    private final GoodsProposalRepository proposals;
    private final ProposalPublication publication;
    private final ObjectMapper mapper;
    private final ExchangeRates exchangeRates;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Created register(Long memberId, String idempotencyKey, SurveyRegistration input) {
        var artist = access.artist(memberId, true);
        String key = null;
        String hash = null;
        if (input.description() != null && input.description().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 65535) {
            throw new InvalidInputException("description: TEXT 저장 가능한 길이를 초과했습니다.");
        }
        if (input.spec() != null) {
            validateText(input.spec().description(), "spec.description");
            validateText(input.spec().shipNote(), "spec.shipNote");
            var countries = input.spec().shipCountryCodes();
            if (countries != null && new HashSet<>(countries).size() != countries.size()) {
                throw new InvalidInputException("spec.shipCountryCodes: 나라 코드를 중복 없이 입력해 주세요.");
            }
            if (countries != null && !java.util.Set.of(java.util.Locale.getISOCountries()).containsAll(countries)) {
                throw new InvalidInputException("spec.shipCountryCodes: ISO 국가 코드를 입력해 주세요.");
            }
        }
        if (idempotencyKey != null) {
            if (!idempotencyKey.matches("[a-zA-Z0-9._:-]{1,128}")) {
                throw new InvalidInputException("Idempotency-Key: 형식을 확인해 주세요.");
            }
            key = SecretTokens.hash(idempotencyKey);
            hash = fingerprint(input);
            var existing = surveys.findByArtistIdAndRegistrationKey(artist.getId(), key);
            if (existing.isPresent()) {
                if (!hash.equals(existing.get().getRegistrationHash())) throw new CustomException(Error.CONFLICT);
                return created(existing.get(), input.sourceProposalId());
            }
        }
        var source = publication.lockSent(input.sourceProposalId(), artist.getId());
        if (!input.deadline().isAfter(LocalDate.now()) || input.deadline().getYear() > 9999) {
            throw new InvalidInputException("deadline: 수요조사 마감일은 미래 날짜여야 합니다.");
        }
        int last = 0;
        for (var tier : input.priceTiers()) {
            if (tier.minQuantity() <= last) throw new InvalidInputException("priceTiers: 기준 수량을 중복 없이 오름차순으로 입력해 주세요.");
            last = tier.minQuantity();
        }
        if (new HashSet<>(input.imageFileIds()).size() != input.imageFileIds().size()) {
            throw new InvalidInputException("imageFileIds: 중복 사진을 등록할 수 없습니다.");
        }
        var images = input.imageFileIds().stream().map(id -> files.findOwnedArtistImageUrl(memberId, id, "PROJECT_IMAGE")).toList();
        var tiers = input.priceTiers().stream().map(tier -> new Survey.PriceTier(tier.minQuantity(), tier.unitPrice())).toList();
        var survey = surveys.save(Survey.open(artist, input.title().strip(), input.goodsType().name(), images,
                tiers, input.maxQuantityPerPerson(), input.goalAmount(), input.deadline().atTime(23, 59, 59), key, hash));
        survey.updateDescription(input.description());
        if (input.spec() != null) {
            survey.updateSpec(input.spec().description(), input.spec().shipCountryCodes(), input.spec().shipNote());
        }
        publication.openedSurvey(source, survey.getId(), LocalDateTime.now());
        return created(survey, input.sourceProposalId());
    }

    @Transactional(readOnly = true)
    public Detail detail(Long surveyId, Long memberId) {
        Survey survey = surveys.findById(surveyId).orElseThrow(() -> new CustomException(Error.NOT_FOUND));
        Member viewer = memberId == null ? null : members.findById(memberId)
                .filter(member -> member.getRole() == MemberRole.USER && member.getMemberType() == MemberType.FAN
                        && member.getStatus() == MemberStatus.ACTIVE)
                .orElse(null);
        String country = viewer == null ? null : viewer.getCountryCode();
        var quote = exchangeRates.displayQuote(viewer == null ? "KRW" : viewer.getDisplayCurrency());
        var own = viewer == null ? null : responses.findBySurveyIdAndMemberId(surveyId, viewer.getId())
                .map(response -> new MyResponse(response.getQuantity(), response.getCountryCode())).orElse(null);
        var totals = responses.totalsByCountry(surveyId);
        var summary = summary(survey, totals);
        var sourceProposal = proposals.findProposerNicknameBySurveyId(surveyId).map(SourceProposal::new).orElse(null);
        var countries = totals.stream().map(total -> new CountryResponse(total.getCountryCode(), total.getQuantity(),
                total.getCountryCode().equals(country))).toList();
        var project = survey.getResultProject();
        Result result = switch (survey.getStatus()) {
            case OPEN -> null;
            case OPENED_AS_PROJECT -> project == null ? null : new Result(project.getId(), project.getGoalAmount(),
                    project.getGoalQuantity(), project.getUnitPrice(), null,
                    quote.price(project.getGoalAmount()), quote.price(project.getUnitPrice()));
            case CANCELLED -> new Result(null, null, null, null, survey.getArtistMessage(), null, null);
        };
        return new Detail(survey.getId(), survey.getSurveyType(), survey.getStatus(), survey.isClosed(LocalDateTime.now()),
                survey.getTitle(), new ArtistSummary(survey.getArtist().getId(), survey.getArtist().getArtistName()),
                survey.getImageUrls(), survey.getGoodsType(), SurveyImage.of(survey, files), survey.getDeadline().toLocalDate(),
                summary.respondentCount(),
                summary.requestedQuantity(), summary.estimatedUnitPrice(), survey.getPriceTiers(), countries,
                new Spec(survey.getSpecDescription(), survey.getMaxQuantityPerPerson(), survey.getShipCountryCodes(), survey.getShipNote()), sourceProposal, own, result,
                quote.price(summary.estimatedUnitPrice()), survey.getPriceTiers().stream()
                .map(tier -> new DisplayPriceTier(tier.minQuantity(), quote.price(tier.unitPrice()))).toList());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SurveyResponses.Saved respond(Long memberId, Long surveyId, int quantity) {
        Member member = memberAccess.lockFan(memberId);
        Survey survey = lockOpen(surveyId);
        String country = member.getCountryCode();
        if (country == null || country.isBlank()) {
            throw new InvalidInputException("현재 위치를 설정한 후 수요조사에 응답해 주세요.");
        }
        Integer limit = survey.getMaxQuantityPerPerson();
        if (limit != null && quantity > limit) throw new CustomException(Error.QUANTITY_LIMIT);
        LocalDateTime now = LocalDateTime.now();
        var existing = responses.findBySurveyIdAndMemberId(surveyId, memberId);
        if (existing.isPresent()) {
            existing.get().update(quantity, country, now);
        } else {
            responses.save(new SurveyResponse(survey, member, quantity, now));
        }
        var totals = summary(survey, responses.totalsByCountry(surveyId));
        return new SurveyResponses.Saved(surveyId, quantity, country, totals.respondentCount(),
                totals.requestedQuantity(), totals.estimatedUnitPrice(),
                exchangeRates.display(totals.estimatedUnitPrice(), member.getDisplayCurrency()));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SurveyResponses.Removed removeResponse(Long memberId, Long surveyId) {
        Member member = memberAccess.lockFan(memberId);
        Survey survey = lockOpen(surveyId);
        responses.findBySurveyIdAndMemberId(surveyId, memberId).ifPresent(responses::delete);
        var totals = summary(survey, responses.totalsByCountry(surveyId));
        return new SurveyResponses.Removed(surveyId, totals.respondentCount(), totals.requestedQuantity(), totals.estimatedUnitPrice(),
                exchangeRates.display(totals.estimatedUnitPrice(), member.getDisplayCurrency()));
    }

    @Transactional(readOnly = true)
    public PageResponse<SurveyResponses.History> history(Long memberId, Pageable page) {
        memberAccess.findFan(memberId);
        LocalDateTime now = LocalDateTime.now();
        return PageResponse.from(responses.findAllByMemberIdOrderByRespondedAtDescIdDesc(memberId, page).map(response -> {
            Survey survey = response.getSurvey();
            Long projectId = survey.getResultProject() == null ? null : survey.getResultProject().getId();
            return new SurveyResponses.History(survey.getId(), survey.getSurveyType(), survey.getTitle(),
                    survey.getArtist().getArtistName(), response.getRespondedAt(), response.getQuantity(),
                    survey.getStatus(), survey.isClosed(now), projectId);
        }));
    }

    private Survey lockOpen(Long surveyId) {
        Survey survey = surveys.findLockedById(surveyId).orElseThrow(() -> new CustomException(Error.NOT_FOUND));
        if (survey.isClosed(LocalDateTime.now())) throw new CustomException(Error.CLOSED);
        return survey;
    }

    static ResponseSummary summary(Survey survey, List<CountryTotal> totals) {
        long count = totals.stream().mapToLong(CountryTotal::getRespondentCount).sum();
        long quantity = totals.stream().mapToLong(CountryTotal::getQuantity).sum();
        return new ResponseSummary(count, quantity, survey.estimatedUnitPrice(quantity));
    }

    record ResponseSummary(long respondentCount, long requestedQuantity, int estimatedUnitPrice) {}

    private static Created created(Survey survey, Long proposalId) {
        return new Created(survey.getId(), Survey.Status.OPEN, proposalId,
                proposalId == null ? null : GoodsProposal.Status.OPENED_AS_SURVEY);
    }

    private String fingerprint(SurveyRegistration input) {
        try {
            return SecretTokens.hash(mapper.writeValueAsString(input));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("수요조사 요청을 비교할 수 없습니다.", exception);
        }
    }

    private static void validateText(String value, String field) {
        if (value != null && value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 65535) {
            throw new InvalidInputException(field + ": TEXT 저장 가능한 길이를 초과했습니다.");
        }
    }

    @Schema(name = "SurveyCreated")
    public record Created(Long surveyId, Survey.Status status, Long sourceProposalId, GoodsProposal.Status proposalStatus) {}

    @Schema(name = "SurveyDetail")
    @TranslationView(type="SURVEY",id="surveyId",fields={"title","specDescription=spec.description","shipNote=spec.shipNote","artistMessage=result.artistMessage"})
    public record Detail(@Schema(example = "11") Long surveyId,
                         @Schema(allowableValues = {"NORMAL", "ENCORE"}, example = "NORMAL") String surveyType,
                         @Schema(example = "OPEN") Survey.Status status, @Schema(example = "false") boolean closed,
                         String title, ArtistSummary artist,
                         List<String> imageUrls,
                         @Schema(description = "굿즈 종류. 공동제작 등록 goodsType에 그대로 보냅니다", example = "KEYRING") String goodsType,
                         @Schema(description = "imageUrls와 같은 순서의 사진과 파일 ID") List<SurveyImage> images,
                         LocalDate deadline, long respondentCount, long requestedQuantity, int estimatedUnitPrice,
                         List<Survey.PriceTier> priceTiers, List<CountryResponse> countryResponses, Spec spec,
                         SourceProposal sourceProposal, MyResponse myResponse, Result result,
                         PriceDisplay displayEstimatedUnitPrice, List<DisplayPriceTier> displayPriceTiers) {}
    public record DisplayPriceTier(int minQuantity, PriceDisplay unitPrice) {}
    public record ArtistSummary(Long artistId, String name) {}
    public record CountryResponse(String countryCode, long quantity, boolean isMyCountry) {}
    public record SourceProposal(String proposerNickname) {}
    public record MyResponse(int quantity, String countryCode) {}
    @Schema(name = "SurveyExpectedSpec", description = "작가가 입력한 예상 정보. 실제 공동제작의 사양·배송 지원은 프로젝트에서 별도 확정")
    public record Spec(@Schema(description = "예상 사양. 기존 자료 또는 미입력 시 null") String description,
                       Integer maxQuantityPerPerson,
                       @Schema(description = "예상 배송 국가. 미입력 시 빈 목록, 실제 배송 지원을 보장하지 않음") List<String> shipCountryCodes,
                       @Schema(description = "예상 배송 안내. 기존 자료 또는 미입력 시 null") String shipNote) {}
    @Schema(name = "SurveyResult")
    public record Result(Long projectId, Long goalAmount, Integer goalQuantity, Integer unitPrice,
                         @Schema(description = "진행하지 않기로 한 경우 작가의 선택 안내", example = "다음 기획에서 만나요.")
                         String artistMessage, PriceDisplay displayGoalAmount, PriceDisplay displayUnitPrice) {}

    @Getter
    @RequiredArgsConstructor
    private enum Error implements BaseErrorCode {
        NOT_FOUND(HttpStatus.NOT_FOUND, "SURVEY404_01", "수요조사를 찾을 수 없습니다."),
        QUANTITY_LIMIT(HttpStatus.BAD_REQUEST, "SURVEY400_01", "1인 최대 수량을 넘었습니다."),
        CLOSED(HttpStatus.CONFLICT, "SURVEY409_01", "마감된 수요조사입니다."),
        CONFLICT(HttpStatus.CONFLICT, "SURVEY409_50", "이미 다른 수요조사에 사용한 요청 키입니다.");

        private final HttpStatus httpStatus;
        private final String code;
        private final String message;
    }
}
