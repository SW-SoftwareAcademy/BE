package com.jogakbo.domain.project.dto.request;

import com.jogakbo.global.common.PageQuery;
import com.jogakbo.global.exception.InvalidInputException;
import org.springframework.data.domain.PageRequest;

import java.util.Locale;
import java.util.Set;

public record ProjectListRequest(String status, String countryCode, PageRequest pageable) {
    private static final Set<String> FILTERS = Set.of("ALL", "SURVEY", "RECRUITING", "PAYMENT", "CLOSED", "PRODUCTION", "SHIPPED");
    private static final Set<String> SUPPORTED_COUNTRIES = Set.of("JP", "US", "PH");

    public static ProjectListRequest parse(String status, String sort, String countryCode, String page, String size) {
        if (!"DEADLINE".equals(sort)) {
            throw new InvalidInputException("sort: DEADLINE만 지원합니다.");
        }
        String selectedCountry = normalizeCountry(countryCode);
        String filter = status == null ? "ALL" : status;
        if (!FILTERS.contains(filter)) {
            throw new InvalidInputException("status: 지원하지 않는 공동제작 상태입니다.");
        }
        return new ProjectListRequest(filter, selectedCountry, PageQuery.parse(page, size));
    }

    private static String normalizeCountry(String countryCode) {
        if (countryCode == null) {
            return null;
        }
        String normalized = countryCode.strip().toUpperCase(Locale.ROOT);
        if (!SUPPORTED_COUNTRIES.contains(normalized)) {
            throw new InvalidInputException("countryCode: 지원하지 않는 나라입니다.");
        }
        return normalized;
    }
}
