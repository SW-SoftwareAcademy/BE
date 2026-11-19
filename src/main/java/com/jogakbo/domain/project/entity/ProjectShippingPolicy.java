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
    @Column(nullable = false, updatable = false)
    private Long updatedBy;
    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime savedAt;

    public ProjectShippingPolicy(long version, Map<String, List<ProjectCountry.ShippingTier>> shipping, Long updatedBy) {
        this.version = version;
        this.shipping = Map.copyOf(shipping);
        this.updatedBy = updatedBy;
    }
}
