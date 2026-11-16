package com.jogakbo.domain.project.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Getter
@Entity
@Table(name = "project_updates", indexes =
        @Index(name = "idx_project_updates_created", columnList = "project_id,country_code,created_at,id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProjectUpdate {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long projectId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private Type updateType;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(length = 500)
    private String description;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 2)
    private String countryCode;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> imageUrls;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public List<String> getImageUrls() {
        return Objects.requireNonNullElse(imageUrls, List.of());
    }

    public enum Type { DEPARTED, PRODUCTION_STARTED, ARTIST_NEWS, SHIPPED }
}
