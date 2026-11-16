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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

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

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private List<ShippingTier> shippingTiers;

    public int getFeePerUnit() {
        List<ShippingTier> tiers = shippingTiers.stream()
                .sorted(Comparator.comparingInt(ShippingTier::fromQuantity)).toList();
        int fee = tiers.getFirst().feePerUnit();
        for (ShippingTier tier : tiers) {
            if (tier.fromQuantity() > quantity) {
                break;
            }
            fee = tier.feePerUnit();
        }
        return fee;
    }

    public record ShippingTier(int fromQuantity, int feePerUnit) {}
}
