package com.jogakbo.domain.project.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

@Getter
@Entity
@Table(name = "project_countries", uniqueConstraints = @UniqueConstraint(
        name = "uk_project_countries", columnNames = {"project_id", "country_code"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProjectCountry {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long projectId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 2)
    private String countryCode;

    private int quantity;
    private int participantCount;
    private Integer paymentCapacityQuantity;
    @ColumnDefault("0")
    private int domesticShippingFee;
    @Column(precision = 5, scale = 4)
    private BigDecimal dutiesTaxRate;
    @Column(length = 50)
    private String carrier;
    @Column(length = 50)
    private String trackingNumber;
    @Column(length = 500)
    private String trackingUrl;
    private LocalDateTime shippedAt;
    @Column(length = 64)
    private String shipmentKey;
    private Integer shipmentAffectedCount;
    private Boolean shipmentCompletedProject;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private List<ShippingTier> shippingTiers;

    public static ProjectCountry forProject(long projectId, String countryCode, List<ShippingTier> shippingTiers) {
        return forProject(projectId,countryCode,shippingTiers,null);
    }

    public static ProjectCountry forProject(long projectId, String countryCode, List<ShippingTier> shippingTiers, BigDecimal dutiesTaxRate) {
        ProjectCountry country = new ProjectCountry();
        country.dutiesTaxRate=dutiesTaxRate;
        country.projectId = projectId;
        country.countryCode = countryCode;
        country.shippingTiers = List.copyOf(shippingTiers);
        return country;
    }

    public void capturePaymentCapacity() {
        if (paymentCapacityQuantity == null) {
            paymentCapacityQuantity = quantity;
        }
    }

    public void ship(String carrier, String number, String url, LocalDateTime now, String key,
                     int affectedCount, boolean completedProject) {
        this.carrier = carrier;
        trackingNumber = number;
        trackingUrl = url;
        shippedAt = now;
        shipmentKey = key;
        shipmentAffectedCount = affectedCount;
        shipmentCompletedProject = completedProject;
    }

    public void adjustBoarding(int quantityDelta, int participantDelta) {
        quantity = Math.addExact(quantity, quantityDelta);
        participantCount = Math.addExact(participantCount, participantDelta);
        if (quantity < 0 || participantCount < 0) {
            throw new IllegalStateException("나라별 탑승 수량과 인원이 음수가 될 수 없습니다.");
        }
    }

    public List<ShippingTier> getSortedShippingTiers() {
        return shippingTiers.stream().sorted(Comparator.comparingInt(ShippingTier::fromQuantity)).toList();
    }

    public int getFeePerUnit() {
        return shippingTierAt(quantity, getSortedShippingTiers()).feePerUnit();
    }

    public ShippingTier shippingTierAt(long quantity, List<ShippingTier> tiers) {
        ShippingTier applied = tiers.getFirst();
        for (ShippingTier tier : tiers) {
            if (tier.fromQuantity() > quantity) {
                break;
            }
            applied = tier;
        }
        return applied;
    }

    public record ShippingTier(int fromQuantity, int feePerUnit) {}
}
