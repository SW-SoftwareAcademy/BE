package com.jogakbo.domain.terms.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.HashMap;
import java.util.Map;

@Getter
@Entity
@Table(name = "published_terms")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PublishedTerms {
    @Id
    @Column(length = 30)
    private String termsId;
    @Column(nullable = false)
    private String title;
    @Column(nullable = false)
    private boolean required;
    @Column(nullable = false)
    private boolean canView;
    @Lob
    private String content;
    /** 키는 en, ja, fil. 한국어 원문은 위 title, content 다. */
    @ElementCollection
    @CollectionTable(name = "published_terms_translations", joinColumns = @JoinColumn(name = "terms_id"))
    @MapKeyColumn(name = "language_code", length = 3, nullable = false)
    private Map<String, TermsText> translations = new HashMap<>();

    public void translate(String language, String title, String content) {
        translations.put(language, new TermsText(title, content));
    }

    /** 해당 언어가 없으면 fil 은 영어, 그 밖에는 한국어 원문을 준다. 약관 목록이 비는 일은 없다. */
    public TermsText textFor(String language) {
        TermsText text = translations.get(language);
        if (text == null && "fil".equals(language)) text = translations.get("en");
        if (text == null || (canView && (text.getContent() == null || text.getContent().isBlank()))) {
            return new TermsText(title, content);
        }
        return text;
    }

    public static PublishedTerms publish(String id, String title,
                                         boolean required, boolean canView, String content) {
        if (title == null || title.isBlank()
                || (canView && (content == null || content.isBlank() || content.startsWith("<")))) {
            throw new IllegalArgumentException("승인·게시된 실제 약관이 필요합니다.");
        }
        PublishedTerms terms = new PublishedTerms();
        terms.termsId = id;
        terms.title = title;
        terms.required = required;
        terms.canView = canView;
        terms.content = canView ? content : null;
        return terms;
    }
}
