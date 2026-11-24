package com.jogakbo.domain.support.service;

import com.jogakbo.domain.common.service.QueryLanguage;
import com.jogakbo.domain.support.dto.response.FaqsResponse;
import com.jogakbo.domain.support.repository.FaqRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FaqQueryService {
    private final QueryLanguage languages;
    private final FaqRepository faqs;

    @Transactional(readOnly = true)
    public FaqsResponse list(String lang, Long memberId) {
        String language = languages.resolve(lang, memberId);
        return new FaqsResponse(faqs.findTranslated(language).stream()
                .map(row -> new FaqsResponse.Item(row.getFaqId(), row.getQuestion(), row.getAnswer())).toList());
    }
}
