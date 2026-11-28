package com.jogakbo.domain.translation.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Entity @Getter @NoArgsConstructor
@Table(name="content_translations", uniqueConstraints=@UniqueConstraint(name="uk_translation_target",
        columnNames={"target_type","target_id","field_name","language_code"}),
        indexes=@Index(name="idx_translation_status",columnList="status,updated_at"))
public class ContentTranslation {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(nullable=false,length=30) private String targetType;
    @Column(nullable=false) private Long targetId;
    @Column(nullable=false,length=40) private String fieldName;
    @Column(nullable=false,length=5) private String languageCode;
    @Column(nullable=false,columnDefinition="CHAR(64)") private String sourceHash;
    @Column(length=5) private String sourceLanguage;
    @Column(columnDefinition="TEXT") private String translatedText;
    @Column(nullable=false,length=10) private String status;
    @Column(length=30) private String failureCode;
    @Column(nullable=false) private int attemptCount;
    @Column(length=40) private String engine;
    @Column(nullable=false) private LocalDateTime createdAt;
    @Column(nullable=false) private LocalDateTime updatedAt;
}
