package com.jogakbo.domain.project.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.project.dto.request.ShippingPolicyUpdate;
import com.jogakbo.domain.project.entity.ProjectCountry.ShippingTier;
import com.jogakbo.domain.project.entity.ProjectShippingPolicy;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.domain.project.repository.ProjectShippingPolicyRepository;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class ProjectShippingPolicies {
    public static final Set<String> SUPPORTED_COUNTRIES = Set.of("JP", "US", "PH");
    private final ProjectShippingPolicyRepository policies;
    private final MemberAccess members;
    private final ProjectRepository projects;

    @Transactional(readOnly = true)
    public View view(Long adminId) {
        members.findAdmin(adminId);
        Snapshot snapshot = current();
        List<Country> shipping = snapshot.shipping().entrySet().stream()
                .sorted(Map.Entry.comparingByKey()).map(entry -> new Country(entry.getKey(), entry.getValue())).toList();
        return new View(snapshot.version(), shipping, "NEW_PROJECTS", snapshot.savedAt());
    }

    @Transactional
    public Saved update(Long adminId, ShippingPolicyUpdate input) {
        members.findAdmin(adminId);
        Snapshot current = current();
        if (input.expectedVersion() != current.version()) throw conflict();
        Map<String, List<ShippingTier>> merged = new HashMap<>(current.shipping());
        Set<String> seen = new HashSet<>();
        for (var country : input.countries()) {
            if (!SUPPORTED_COUNTRIES.contains(country.countryCode()) || !seen.add(country.countryCode())) {
                throw new InvalidInputException("countries: 지원하는 나라를 중복 없이 입력해 주세요.");
            }
            var tiers = country.tiers().stream().map(tier -> new ShippingTier(tier.fromQuantity(), tier.feePerUnit())).toList();
            validateTiers(tiers);
            merged.put(country.countryCode(), tiers);
        }
        ProjectShippingPolicy saved;
        try {
            saved = policies.saveAndFlush(new ProjectShippingPolicy(current.version() + 1, merged, adminId));
        } catch (DataIntegrityViolationException exception) {
            String message = exception.getMostSpecificCause().getMessage();
            if (message != null && message.toLowerCase(Locale.ROOT).contains("uk_project_shipping_policy_version")) {
                throw conflict();
            }
            throw exception;
        }
        return new Saved(saved.getVersion(), "NEW_PROJECTS", projects.count(), saved.getSavedAt());
    }

    Snapshot current() {
        return policies.findFirstByOrderByVersionDesc()
                .map(policy -> new Snapshot(policy.getVersion(), policy.getShipping(), policy.getSavedAt()))
                .orElseGet(() -> new Snapshot(0, Map.of(), null));
    }

    public Set<String> configuredShippingCountries() {
        return current().shipping().keySet();
    }

    @Transactional(readOnly = true)
    public RegistrationSnapshot registrationSnapshot() {
        var snapshot = current();
        var shipping = new TreeMap<String, List<ShippingTier>>();
        snapshot.shipping().forEach((country, tiers) -> {
            if (SUPPORTED_COUNTRIES.contains(country)) shipping.put(country, List.copyOf(tiers));
        });
        return new RegistrationSnapshot(snapshot.version(), Map.copyOf(shipping));
    }

    public record RegistrationSnapshot(long version, Map<String, List<ShippingTier>> shipping) {}

    private static void validateTiers(List<ShippingTier> tiers) {
        int previousQuantity = 0;
        int previousFee = Integer.MAX_VALUE;
        for (ShippingTier tier : tiers) {
            if ((previousQuantity == 0 && tier.fromQuantity() != 1)
                    || tier.fromQuantity() <= previousQuantity || tier.feePerUnit() > previousFee) {
                throw new InvalidInputException("tiers: 첫 수량은 1이며 수량은 오름차순, 배송비는 같거나 낮아야 합니다.");
            }
            previousQuantity = tier.fromQuantity();
            previousFee = tier.feePerUnit();
        }
    }

    private static CustomException conflict() {
        return new CustomException(ProjectErrorCode.STUDIO_CONFLICT);
    }

    record Snapshot(long version, Map<String, List<ShippingTier>> shipping, LocalDateTime savedAt) {}
    @Schema(name = "ShippingPolicyCountry")
    public record Country(@Schema(example = "JP") String countryCode, List<ShippingTier> tiers) {}
    public record View(@Schema(example = "4") long version, List<Country> shipping,
                       @Schema(example = "NEW_PROJECTS") String effectiveScope,
                       @Schema(example = "2026-11-19T14:20:00") LocalDateTime updatedAt) {}
    public record Saved(@Schema(example = "5") long version, @Schema(example = "NEW_PROJECTS") String effectiveScope,
                        @Schema(example = "9") long existingProjectCountUnchanged,
                        @Schema(example = "2026-11-19T14:30:00") LocalDateTime savedAt) {}
}
