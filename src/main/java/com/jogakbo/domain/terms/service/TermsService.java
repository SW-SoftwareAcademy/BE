package com.jogakbo.domain.terms.service;

import com.jogakbo.domain.common.service.QueryLanguage;
import com.jogakbo.domain.terms.dto.request.AgreementRequest;
import com.jogakbo.domain.terms.dto.response.TermsResponse;
import com.jogakbo.domain.terms.dto.response.TermsResponse.TermsItem;
import com.jogakbo.domain.terms.entity.MemberAgreement;
import com.jogakbo.domain.terms.entity.PublishedTerms;
import com.jogakbo.domain.terms.exception.TermsErrorCode;
import com.jogakbo.domain.terms.repository.MemberAgreementRepository;
import com.jogakbo.domain.terms.repository.PublishedTermsRepository;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TermsService {
    private static final String MARKETING = "MARKETING";
    private static final List<String> SIGNUP_IDS = List.of("SERVICE_TERMS", "PRIVACY", "AGE_OVER14", MARKETING);
    private final PublishedTermsRepository termsRepository;
    private final MemberAgreementRepository agreementRepository;
    private final QueryLanguage languages;

    @Value("${app.auth.artist-terms-ids:}")
    private String artistTermsIds;

    @Transactional(readOnly = true)
    public TermsResponse getTerms(String group, String lang, Long memberId) {
        String language = languages.resolve(lang, memberId);
        List<PublishedTerms> published = switch (group) {
            case "SIGNUP" -> publishedSignupTerms(termsRepository.findAllById(SIGNUP_IDS));
            case "ARTIST" -> getArtistTerms();
            default -> throw new InvalidInputException("group: SIGNUP 또는 ARTIST를 입력해야 합니다.");
        };
        return new TermsResponse(published.stream().map(t -> item(t, language)).toList());
    }

    private static TermsItem item(PublishedTerms terms, String language) {
        var text = "ko".equals(language) ? null : terms.textFor(language);
        return new TermsItem(terms.getTermsId(), text == null ? terms.getTitle() : text.getTitle(),
                terms.isRequired(), terms.isCanView(),
                !terms.isCanView() ? null : text == null ? terms.getContent() : text.getContent());
    }

    @Transactional
    public void accept(Long memberId, List<AgreementRequest> agreements) {
        List<PublishedTerms> published = publishedSignupTerms(termsRepository.findByTermsIdInOrderByTermsId(SIGNUP_IDS));
        if (published.isEmpty()) {
            throw new CustomException(TermsErrorCode.SIGNUP_TERMS_UNAVAILABLE);
        }
        Map<String, AgreementRequest> byId = validateAgreements(published, agreements, false);
        agreementRepository.saveAll(published.stream().map(t -> MemberAgreement.of(memberId, t.getTermsId(),
                byId.get(t.getTermsId()).agreed())).toList());
    }

    @Transactional
    public void acceptArtist(Long memberId, List<AgreementRequest> agreements) {
        List<PublishedTerms> published = getArtistTerms();
        if (published.isEmpty()) {
            throw new CustomException(TermsErrorCode.SIGNUP_TERMS_UNAVAILABLE);
        }
        var byId = validateAgreements(published, agreements, true);
        var existing = agreementRepository.findByMemberIdAndTermsIdIn(memberId, byId.keySet()).stream()
                .collect(Collectors.toMap(MemberAgreement::getTermsId, Function.identity()));
        for (PublishedTerms terms : published) {
            MemberAgreement agreement = existing.get(terms.getTermsId());
            if (agreement == null) {
                agreementRepository.save(MemberAgreement.of(memberId, terms.getTermsId(), true));
            } else {
                agreement.accept();
            }
        }
    }

    private static Map<String, AgreementRequest> validateAgreements(List<PublishedTerms> published,
                                                                    List<AgreementRequest> agreements,
                                                                    boolean allRequired) {
        Set<String> termsIds = published.stream().map(PublishedTerms::getTermsId).collect(Collectors.toSet());
        if (agreements == null || agreements.size() != termsIds.size()
                || agreements.stream().anyMatch(Objects::isNull)
                || !agreements.stream().map(AgreementRequest::termsId).collect(Collectors.toSet())
                        .equals(termsIds)) {
            throw new InvalidInputException("agreements: 중복 없이 네 항목을 모두 보내야 합니다.");
        }
        Map<String, AgreementRequest> byId = agreements.stream()
                .collect(Collectors.toMap(AgreementRequest::termsId, Function.identity()));
        for (PublishedTerms terms : published) {
            AgreementRequest agreement = byId.get(terms.getTermsId());
            if (agreement.agreed() == null) throw new InvalidInputException("agreements.agreed: 필수입니다.");
            if ((allRequired || terms.isRequired()) && !agreement.agreed()) {
                throw new CustomException(TermsErrorCode.REQUIRED_TERMS_MISSING);
            }
        }
        return byId;
    }

    @Transactional(readOnly = true)
    public Optional<LocalDateTime> findSignupMarketingAgreedAt(Long memberId) {
        return agreementRepository.findByMemberIdAndTermsIdAndAgreedTrue(memberId, MARKETING)
                .map(MemberAgreement::getRecordedAt);
    }

    private List<PublishedTerms> publishedSignupTerms(List<PublishedTerms> terms) {
        List<PublishedTerms> ordered = publishedGroup(terms, SIGNUP_IDS);
        if (ordered.stream().anyMatch(t -> t.isRequired() != !t.getTermsId().equals(MARKETING))) {
            return List.of();
        }
        return ordered;
    }

    private List<PublishedTerms> getArtistTerms() {
        List<String> ids = Arrays.stream(artistTermsIds.split(",", -1)).map(String::trim).toList();
        if (ids.size() != 4 || ids.stream().anyMatch(String::isBlank) || ids.stream().distinct().count() != ids.size()
                || !Collections.disjoint(ids, SIGNUP_IDS)) {
            return List.of();
        }
        return publishedGroup(termsRepository.findAllById(ids), ids);
    }

    private List<PublishedTerms> publishedGroup(List<PublishedTerms> terms, List<String> ids) {
        Map<String, PublishedTerms> byId = terms.stream()
                .collect(Collectors.toMap(PublishedTerms::getTermsId, Function.identity()));
        if (!byId.keySet().containsAll(ids) || terms.stream().anyMatch(t ->
                t.isCanView() && (t.getContent() == null || t.getContent().isBlank()))) {
            return List.of();
        }
        return ids.stream().map(byId::get).toList();
    }
}
