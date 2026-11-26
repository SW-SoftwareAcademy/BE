package com.jogakbo.domain.project.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Getter
@Entity
@Table(name = "project_shipping_policies", uniqueConstraints = @UniqueConstraint(
        name = "uk_project_shipping_policy_version", columnNames = "policy_version"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProjectShippingPolicy {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "policy_version", nullable = false, updatable = false)
    private long version;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, updatable = false)
    private Map<String, List<ProjectCountry.ShippingTier>> shipping;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(updatable = false)
    private Set<String> disabledCountries;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(updatable = false)
    private Map<String, java.math.BigDecimal> dutiesTaxRates;
    @Column(nullable = false, updatable = false)
    private Long updatedBy;
    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime savedAt;

    public ProjectShippingPolicy(long version, Map<String, List<ProjectCountry.ShippingTier>> shipping, Long updatedBy) {
        this(version, shipping, Set.of(), updatedBy);
    }

    public ProjectShippingPolicy(long version, Map<String, List<ProjectCountry.ShippingTier>> shipping,
                                 Set<String> disabledCountries, Long updatedBy) {
        this(version, shipping, disabledCountries, Map.of(), updatedBy);
    }

    public ProjectShippingPolicy(long version, Map<String, List<ProjectCountry.ShippingTier>> shipping,
                                 Set<String> disabledCountries, Map<String, java.math.BigDecimal> dutiesTaxRates, Long updatedBy) {
        this.dutiesTaxRates=Map.copyOf(dutiesTaxRates);
        this.version = version;
        this.shipping = Map.copyOf(shipping);
        this.disabledCountries = Set.copyOf(disabledCountries);
        this.updatedBy = updatedBy;
    }

    public Map<String, java.math.BigDecimal> getDutiesTaxRates() { return dutiesTaxRates==null?Map.of():dutiesTaxRates; }

    public Set<String> getDisabledCountries() {
        return disabledCountries == null ? Set.of() : disabledCountries;
    }
}
