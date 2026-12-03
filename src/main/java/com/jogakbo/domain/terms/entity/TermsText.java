package com.jogakbo.domain.terms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 승인해 등록한 언어별 약관 문구. 기계 번역하지 않는다. */
@Getter
@Embeddable
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TermsText {
    @Column(nullable = false)
    private String title;
    @Column(columnDefinition = "longtext")
    private String content;
}
