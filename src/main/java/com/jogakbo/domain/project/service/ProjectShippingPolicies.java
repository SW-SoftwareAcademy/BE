package com.jogakbo.domain.project.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.common.entity.OperationAuditLog;
import com.jogakbo.domain.common.exception.OperationErrorCode;
import com.jogakbo.domain.common.repository.OperationAuditLogRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.dto.request.CountrySupportUpdate;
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
import org.springframework.transaction.annotation.Isolation;

import java.time.LocalDateTime;
import java.util.*;
import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
public class ProjectShippingPolicies {
    public static final Set<String> SUPPORTED_COUNTRIES = Set.of("JP", "US", "PH");
    private final ProjectShippingPolicyRepository policies;
    private final MemberAccess members;
    private final com.jogakbo.domain.member.repository.MemberRepository memberRepository;
    private final ProjectRepository projects;
    private final OperationAuditLogRepository auditLogs;

    @Transactional(readOnly = true)
    public View view(Long adminId) {
        members.findAdmin(adminId);
        Snapshot snapshot = current();
        List<Country> shipping = snapshot.shipping().entrySet().stream()
                .sorted(Map.Entry.comparingByKey()).map(entry -> new Country(entry.getKey(), entry.getValue(), null, snapshot.dutiesTaxRates().get(entry.getKey()))).toList();
        var payment = new PaymentPolicy(com.jogakbo.domain.settlement.entity.Settlement.FEE_RATE, Participation.PERSONAL_PAYMENT_WINDOW_HOURS, null, null, PaymentReminderService.REMINDER_INTERVAL_HOURS, com.jogakbo.domain.settlement.entity.Settlement.CARD_SETTLEMENT_DAYS,
                null, null, Project.DEFAULT_PAYMENT_WINDOW_HOURS);
        return new View(snapshot.version(), shipping, "NEW_PROJECTS", snapshot.savedAt(), countrySupport(snapshot), payment, snapshot.updatedBy(), snapshot.updatedBy()==null?null:memberRepository.findById(snapshot.updatedBy()).map(Member::getNickname).orElse(null));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Saved update(Long adminId, ShippingPolicyUpdate input) {
        Member admin = members.findAdmin(adminId);
        Snapshot current = lockCurrent();
        if (input.expectedVersion() != current.version()) throw conflict();
        Map<String, List<ShippingTier>> merged = new HashMap<>(current.shipping());
        Map<String,BigDecimal> taxes=new HashMap<>(current.dutiesTaxRates());
        Set<String> seen = new HashSet<>();
        for (var country : input.countries()) {
            if (!SUPPORTED_COUNTRIES.contains(country.countryCode()) || !seen.add(country.countryCode())) {
                throw new InvalidInputException("countries: 지원하는 나라를 중복 없이 입력해 주세요.");
            }
            var tiers = country.tiers().stream().map(tier -> new ShippingTier(tier.fromQuantity(), tier.feePerUnit())).toList();
            validateTiers(tiers);
            merged.put(country.countryCode(), tiers);
            if(country.dutiesTaxRate()!=null)taxes.put(country.countryCode(),country.dutiesTaxRate());
        }
        ProjectShippingPolicy saved;
        try {
            saved = policies.saveAndFlush(new ProjectShippingPolicy(current.version() + 1, merged, current.disabledCountries(), taxes, adminId));
        } catch (DataIntegrityViolationException exception) {
            String message = exception.getMostSpecificCause().getMessage();
            if (message != null && message.toLowerCase(Locale.ROOT).contains("uk_project_shipping_policy_version")) {
                throw conflict();
            }
            throw exception;
        }
        audit(admin, current, saved, "SHIPPING_POLICY_UPDATED", "나라별 묶음 배송비", "신규 공동제작 배송비 설정 변경");
        return new Saved(saved.getVersion(), "NEW_PROJECTS", projects.count(), saved.getSavedAt());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CountrySupportSaved updateCountry(Long adminId, String code, CountrySupportUpdate input) {
        Member admin = members.findAdmin(adminId);
        if (!code.matches("[A-Z]{2}")) throw new InvalidInputException("countryCode: 대문자 두 글자 코드를 입력해 주세요.");
        if (!SUPPORTED_COUNTRIES.contains(code)) {
            if (Set.of("KR", "CN", "TH").contains(code)) throw new CustomException(OperationErrorCode.CONFLICT);
            throw new CustomException(OperationErrorCode.NOT_FOUND);
        }
        Snapshot current = lockCurrent();
        if (input.expectedVersion() != current.version()) throw new CustomException(OperationErrorCode.CONFLICT);
        if (input.enabled() == !current.disabledCountries().contains(code)) {
            return new CountrySupportSaved(code, input.enabled(), current.version(), "NEW_PROJECTS");
        }
        var disabled = new HashSet<>(current.disabledCountries());
        if (input.enabled()) disabled.remove(code); else disabled.add(code);
        ProjectShippingPolicy saved;
        try {
            saved = policies.saveAndFlush(new ProjectShippingPolicy(current.version() + 1, current.shipping(), disabled, current.dutiesTaxRates(), adminId));
        } catch (DataIntegrityViolationException exception) {
            String detail = exception.getMostSpecificCause().getMessage();
            if (detail != null && detail.toLowerCase(Locale.ROOT).contains("uk_project_shipping_policy_version")) {
                throw new CustomException(OperationErrorCode.CONFLICT);
            }
            throw exception;
        }
        audit(admin, current, saved, "COUNTRY_SUPPORT_CHANGED", code + " 신규 배송 지원",
                code + (input.enabled() ? " 배송 지원 사용" : " 배송 지원 중지"));
        return new CountrySupportSaved(code, input.enabled(), saved.getVersion(), "NEW_PROJECTS");
    }

    Snapshot current() {
        return policies.findFirstByOrderByVersionDesc()
                .map(ProjectShippingPolicies::snapshot)
                .orElseGet(() -> new Snapshot(0, Map.of(), Set.of(), null, Map.of(), null));
    }

    Snapshot lockCurrent() {
        // Recheck the head after waiting: another writer may have appended a newer snapshot.
        for (;;) {
            var head = policies.findFirstByOrderByVersionDesc();
            if (head.isEmpty()) return new Snapshot(0, Map.of(), Set.of(), null, Map.of(), null);
            var locked = policies.findLockedById(head.get().getId()).orElseThrow();
            if (current().version() == locked.getVersion()) return snapshot(locked);
        }
    }

    private static Snapshot snapshot(ProjectShippingPolicy policy) {
        return new Snapshot(policy.getVersion(), policy.getShipping(), policy.getDisabledCountries(), policy.getSavedAt(),policy.getDutiesTaxRates(),policy.getUpdatedBy());
    }

    public Set<String> configuredShippingCountries() {
        return current().availableShipping().keySet();
    }

    @Transactional(readOnly = true)
    public RegistrationSnapshot registrationSnapshot() {
        var snapshot = current();
        var shipping = new TreeMap<String, List<ShippingTier>>();
        snapshot.availableShipping().forEach((country, tiers) -> {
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

    private void audit(Member admin, Snapshot before, ProjectShippingPolicy after, String action, String title, String summary) {
        auditLogs.save(OperationAuditLog.settings(action, after.getId(), title, admin.getId(), admin.getNickname(), summary,
                auditValues(before.version(), before.shipping(), before.disabledCountries(),before.dutiesTaxRates()),
                auditValues(after.getVersion(), after.getShipping(), after.getDisabledCountries(),after.getDutiesTaxRates())));
    }

    private static Map<String, Object> auditValues(long version, Map<String, List<ShippingTier>> shipping, Set<String> disabled, Map<String,BigDecimal> dutiesTaxRates) {
        return Map.of("version", version, "shipping", shipping, "disabledCountries", disabled.stream().sorted().toList(),"dutiesTaxRates",dutiesTaxRates);
    }

    private static List<CountrySupport> countrySupport(Snapshot snapshot) {
        return List.of(
                new CountrySupport("JP", "JPY", !snapshot.disabledCountries().contains("JP"), List.of("CARD", "USDC"), true, null),
                new CountrySupport("US", "USD", !snapshot.disabledCountries().contains("US"), List.of("CARD", "USDC"), true, null),
                new CountrySupport("PH", "PHP", !snapshot.disabledCountries().contains("PH"), List.of("CARD", "USDC"), true, null),
                new CountrySupport("CN", "CNY", false, List.of(), false, "운영 지원 범위가 확정되지 않았습니다."),
                new CountrySupport("TH", "THB", false, List.of(), false, "운영 지원 범위가 확정되지 않았습니다."));
    }

    record Snapshot(long version, Map<String, List<ShippingTier>> shipping, Set<String> disabledCountries, LocalDateTime savedAt, Map<String,BigDecimal> dutiesTaxRates, Long updatedBy) {
        Map<String, List<ShippingTier>> availableShipping() {
            var available = new HashMap<String, List<ShippingTier>>();
            shipping.forEach((code, tiers) -> {
                if (SUPPORTED_COUNTRIES.contains(code) && !disabledCountries.contains(code)) available.put(code, tiers);
            });
            return Map.copyOf(available);
        }
    }
    @Schema(name = "OperationCountrySupport")
    public record CountrySupport(String countryCode, String displayCurrency, boolean enabled,
                                 List<String> paymentMethods, boolean toggleAllowed, String disabledReason) {}
    public record CountrySupportSaved(String countryCode, boolean enabled, long version, String effectiveScope) {}
    @Schema(name = "ShippingPolicyCountry")
    public record Country(@Schema(example = "JP") String countryCode, List<ShippingTier> tiers,
                          @Schema(description = "신규 등록용 국내 배송비 정책 미정. null은 0원이 아닙니다.", nullable = true) Integer domesticShippingFee,
                          @Schema(description = "운영자가 저장한 관세·세금 비율. 미설정이면 null, 신규 공동제작부터 적용.", nullable = true) BigDecimal dutiesTaxRate) {}
    @Schema(name = "OperationPaymentPolicy")
    public record PaymentPolicy(
            @Schema(description = "판매 수수료 고정값 0.10", nullable = true) BigDecimal feeRate,
            @Schema(description = "현재 구현의 개인 결제 가능 시간. 전체 프로젝트 기한으로 제한됩니다.", example = "24") int paymentWindowHours,
            @Schema(description = "등록 카드 자동 결제 재시도 미연동", nullable = true) Integer retryIntervalHours,
            @Schema(description = "등록 카드 자동 결제 재시도 미연동", nullable = true) Integer maxAutomaticRetries,
            @Schema(description = "결제 다시 알림 간격 12시간", nullable = true) Integer reminderIntervalHours,
            @Schema(description = "전체 국가 발송 완료일로부터 3일", nullable = true) Integer cardSettlementWithinDays,
            @Schema(description = "USDC 정산 단계 미연동", nullable = true) String usdcPayoutStage,
            @Schema(description = "실제 연동 네트워크 미설정", nullable = true) String network,
            @Schema(description = "개별 지정하지 않은 공동제작 전체 결제 기간 기본값", example = "48") int projectPaymentWindowHours
    ) {}
    public record View(@Schema(example = "4") long version, List<Country> shipping,
                       @Schema(example = "NEW_PROJECTS") String effectiveScope,
                       @Schema(example = "2026-11-19T14:20:00") LocalDateTime updatedAt, List<CountrySupport> countries,
                       PaymentPolicy paymentPolicy, Long updatedBy, String updatedByName) {}
    public record Saved(@Schema(example = "5") long version, @Schema(example = "NEW_PROJECTS") String effectiveScope,
                        @Schema(example = "9") long existingProjectCountUnchanged,
                        @Schema(example = "2026-11-19T14:30:00") LocalDateTime savedAt) {}
}
