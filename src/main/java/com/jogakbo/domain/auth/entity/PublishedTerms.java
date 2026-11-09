package com.jogakbo.domain.auth.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "published_terms")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PublishedTerms {
    @Id
    @Column(length = 30)
    private String termsId;
    @Column(nullable = false, length = 100)
    private String publishedVersion;
    @Column(nullable = false)
    private String title;
    @Column(nullable = false)
    private boolean required;
    @Column(nullable = false)
    private boolean canView;
    @Lob
    private String content;

    public static PublishedTerms publish(String id, String version, String title,
                                         boolean required, boolean canView, String content) {
        if (version == null || version.isBlank() || version.contains("<") || title == null || title.isBlank()
                || (canView && (content == null || content.isBlank() || content.startsWith("<")))) {
            throw new IllegalArgumentException("승인·게시된 실제 약관과 버전이 필요합니다.");
        }
        PublishedTerms terms = new PublishedTerms();
        terms.termsId = id;
        terms.publishedVersion = version;
        terms.title = title;
        terms.required = required;
        terms.canView = canView;
        terms.content = canView ? content : null;
        return terms;
    }
}

