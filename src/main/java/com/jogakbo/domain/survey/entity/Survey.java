package com.jogakbo.domain.survey.entity;

import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.global.common.BaseTimeEntity;
import jakarta.persistence.*;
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
@jakarta.persistence.EntityListeners(com.jogakbo.domain.translation.service.TranslationEntityListener.class)
@Table(name = "surveys", indexes = @Index(name = "idx_survey_status_deadline", columnList = "status,deadline"),
        uniqueConstraints = @UniqueConstraint(name = "uk_survey_registration", columnNames = {"artist_id", "registration_key"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Survey extends BaseTimeEntity {
    public enum Status { OPEN, OPENED_AS_PROJECT, CANCELLED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "artist_id", nullable = false)
    private Artist artist;
    @Column(nullable = false, length = 100)
    private String title;
    @Column(columnDefinition = "TEXT")
    private String description;
    @Column(columnDefinition = "TEXT")
    private String specDescription;
    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> shipCountryCodes;
    @Column(columnDefinition = "TEXT")
    private String shipNote;
    @Column(nullable = false, length = 20)
    private String goodsType;
    @Column(nullable = false, length = 10)
    private String surveyType;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private Status status;
    @Version
    @Column(nullable = false)
    private long version;
    @Column(length = 500)
    private String artistMessage;
    @Column(nullable = false)
    private long cancellationNotifiedCount;
    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> imageUrls;
    @JdbcTypeCode(SqlTypes.JSON)
    private List<PriceTier> priceTiers;
    private Integer maxQuantityPerPerson;
    @Column(nullable = false)
    private Long goalAmount;
    @Column(nullable = false)
    private LocalDateTime deadline;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "result_project_id")
    private Project resultProject;
    @Column(length = 128)
    private String registrationKey;
    @Column(length = 64)
    private String registrationHash;

    public static Survey open(Artist artist, String title, String goodsType, List<String> imageUrls,
                              List<PriceTier> priceTiers, Integer maxQuantityPerPerson, long goalAmount,
                              LocalDateTime deadline, String key, String hash) {
        Survey survey = new Survey();
        survey.artist = artist;
        survey.title = title;
        survey.goodsType = goodsType;
        survey.surveyType = "NORMAL";
        survey.status = Status.OPEN;
        survey.imageUrls = List.copyOf(imageUrls);
        survey.priceTiers = List.copyOf(priceTiers);
        survey.maxQuantityPerPerson = maxQuantityPerPerson;
        survey.goalAmount = goalAmount;
        survey.deadline = deadline;
        survey.registrationKey = key;
        survey.registrationHash = hash;
        return survey;
    }

    public boolean isClosed(LocalDateTime now) {
        return status != Status.OPEN || !now.isBefore(deadline);
    }

    private LocalDateTime earlyClosedAt;

    public void closeEarly(LocalDateTime now) {
        earlyClosedAt = now;
        deadline = now;
    }

    public void updateDescription(String description) {
        this.description = description == null || description.isBlank() ? null : description.strip();
    }

    public void updateSpec(String description, List<String> countryCodes, String note) {
        specDescription = description == null || description.isBlank() ? null : description.strip();
        shipCountryCodes = countryCodes == null ? List.of() : List.copyOf(countryCodes);
        shipNote = note == null || note.isBlank() ? null : note.strip();
    }

    public List<String> getShipCountryCodes() {
        return Objects.requireNonNullElse(shipCountryCodes, List.of());
    }

    public int estimatedUnitPrice(long quantity) {
        int price = priceTiers.getFirst().unitPrice();
        for (PriceTier tier : priceTiers) {
            if (tier.minQuantity() > quantity) break;
            price = tier.unitPrice();
        }
        return price;
    }

    public void openAsProject(Project project) {
        status = Status.OPENED_AS_PROJECT;
        resultProject = project;
    }

    public void cancel(String message, long notifiedCount) {
        status = Status.CANCELLED;
        artistMessage = message;
        cancellationNotifiedCount = notifiedCount;
    }

    public List<String> getImageUrls() {
        return Objects.requireNonNullElse(imageUrls, List.of());
    }

    public record PriceTier(int minQuantity, int unitPrice) {}
}
