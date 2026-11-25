package com.jogakbo.domain.common.service;

import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class QueryLanguage {
    private static final Set<String> SUPPORTED = Set.of("ko", "en", "ja", "fil");
    private final MemberRepository members;

    @Transactional(readOnly = true)
    public String resolve(String lang, Long memberId) {
        if (lang != null) {
            if (!SUPPORTED.contains(lang)) {
                throw new InvalidInputException("lang: ko, en, ja, fil 중 하나를 입력해 주세요.");
            }
            return lang;
        }
        // Signup also accepts region tags (e.g. en-US); locale settings use base languages.
        String saved = memberId == null ? "ko" : members.findById(memberId)
                .map(Member::getPreferredLanguage).orElse("ko");
        String language = Locale.forLanguageTag(saved).getLanguage();
        return SUPPORTED.contains(language) ? language : "ko";
    }
}
