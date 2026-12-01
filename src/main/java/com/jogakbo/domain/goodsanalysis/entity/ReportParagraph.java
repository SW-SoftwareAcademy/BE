package com.jogakbo.domain.goodsanalysis.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Reviewed public prose and its original provenance. Vectors are JSON float arrays. */
@Entity
@Table(name = "report_paragraphs")
public class ReportParagraph {
    @Id
    @Column(length = 100, nullable = false)
    private String id;

    @Column(name = "text_body", columnDefinition = "longtext", nullable = false)
    private String text;

    @Column(name = "country_codes_json", columnDefinition = "longtext", nullable = false)
    private String countryCodes;

    @Column(name = "source_title", length = 200, nullable = false)
    private String sourceTitle;

    @Column(name = "source_url", length = 1000, nullable = false)
    private String sourceUrl;

    @Column(name = "source_file", length = 255, nullable = false)
    private String sourceFile;

    @Column(name = "page_label", length = 20, nullable = false)
    private String page;

    @Column(name = "pdf_page", nullable = false)
    private int pdfPage;

    @Column(name = "source_sha256", length = 64, nullable = false)
    private String sourceSha256;

    @Column(name = "corpus_version", length = 100, nullable = false)
    private String corpusVersion;

    @Column(name = "embedding_model", length = 100, nullable = false)
    private String embeddingModel;

    @Column(name = "dimensions", nullable = false)
    private int dimensions;

    @Column(name = "approved", nullable = false)
    private boolean approved;

    @Column(name = "vector_json", columnDefinition = "longtext", nullable = false)
    private String vector;

    protected ReportParagraph() {}
}
