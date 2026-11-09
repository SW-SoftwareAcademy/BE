package com.jogakbo.domain.auth.service;

import com.jogakbo.global.exception.InvalidInputException;
import com.jogakbo.domain.auth.dto.request.AgreementRequest;
import com.jogakbo.domain.auth.entity.MemberAgreement;
import com.jogakbo.domain.auth.entity.PublishedTerms;
import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.domain.auth.repository.MemberAgreementRepository;
import com.jogakbo.domain.auth.repository.PublishedTermsRepository;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TermsService {
    private static final Set<String> IDS = Set.of("SERVICE_TERMS", "PRIVACY", "AGE_OVER14", "MARKETING");
    private final PublishedTermsRepository termsRepository;
    private final MemberAgreementRepository agreementRepository;

    @Transactional(readOnly = true)
    public TermsResponse getTerms() {
        return new TermsResponse(requirePublished(termsRepository.findAll()).stream()
                .sorted(Comparator.comparingInt(t -> List.of("SERVICE_TERMS", "PRIVACY", "AGE_OVER14", "MARKETING")
                        .indexOf(t.getTermsId())))
                .map(t -> new TermsItem(t.getTermsId(), t.getPublishedVersion(), t.getTitle(),
                        t.isRequired(), t.isCanView(), t.getContent())).toList());
    }

    @Transactional
    public void accept(Long memberId, List<AgreementRequest> agreements) {
        List<PublishedTerms> published = requirePublished(termsRepository.findPublishedForSignup());
        if (agreements == null || agreements.size() != 4
                || agreements.stream().anyMatch(Objects::isNull)
                || !agreements.stream().map(AgreementRequest::termsId).collect(Collectors.toSet()).equals(IDS)) {
            throw new InvalidInputException("agreements: 중복 없이 네 항목을 모두 보내야 합니다.");
        }
        Map<String, AgreementRequest> byId = agreements.stream()
                .collect(Collectors.toMap(AgreementRequest::termsId, Function.identity()));
        for (PublishedTerms terms : published) {
            AgreementRequest agreement = byId.get(terms.getTermsId());
            if (!terms.getPublishedVersion().equals(agreement.version())) {
                throw new CustomException(AuthErrorCode.TERMS_CHANGED);
            }
            if (agreement.agreed() == null) throw new InvalidInputException("agreements.agreed: 필수입니다.");
            if (terms.isRequired() && !agreement.agreed()) {
                throw new CustomException(AuthErrorCode.REQUIRED_TERMS_MISSING);
            }
        }
        agreementRepository.saveAll(published.stream().map(t -> MemberAgreement.of(memberId, t.getTermsId(),
                t.getPublishedVersion(), byId.get(t.getTermsId()).agreed())).toList());
    }

    private List<PublishedTerms> requirePublished(List<PublishedTerms> terms) {
        if (terms.size() != 4 || !terms.stream().map(PublishedTerms::getTermsId).collect(Collectors.toSet()).equals(IDS)
                || terms.stream().anyMatch(t -> t.isRequired() != !t.getTermsId().equals("MARKETING")
                || t.getPublishedVersion() == null || t.getPublishedVersion().isBlank() || t.getPublishedVersion().contains("<")
                || (t.isCanView() && (t.getContent() == null || t.getContent().isBlank())))) {
            throw new IllegalStateException("가입 약관의 실제 게시 자료가 구성되지 않았습니다.");
        }
        return terms;
    }

    public record TermsResponse(List<TermsItem> terms) {}
    public record TermsItem(String termsId, String version, String title, boolean required,
                            boolean canView, String content) {}
}
