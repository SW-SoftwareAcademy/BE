package com.jogakbo.domain.common.dto.request;

import com.jogakbo.global.common.PageQuery;
import com.jogakbo.global.exception.InvalidInputException;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Set;

public record AuditLogQuery(String category, String keyword, LocalDateTime from, LocalDateTime until, PageRequest page) {
    private static final Set<String> CATEGORIES = Set.of("APPLICATION", "CHANGE_REQUEST", "REPORT", "PROJECT", "PAYMENT",
            "SETTLEMENT", "MEMBER", "SUPPORT", "SETTINGS");

    public static AuditLogQuery parse(String category, String keyword, String from, String to, String page, String size) {
        if (category != null && !category.equals("ALL") && !CATEGORIES.contains(category)) {
            throw new InvalidInputException("category: 지원하지 않는 처리 기록 분류입니다.");
        }
        LocalDate end = to == null ? LocalDate.now(ZoneId.of("Asia/Seoul")) : date("to", to);
        LocalDate start = from == null ? end.minusDays(6) : date("from", from);
        if (start.isAfter(end)) throw new InvalidInputException("from: 종료일보다 늦을 수 없습니다.");
        String pattern = null;
        if (keyword != null && !keyword.isBlank()) {
            String text = keyword.strip();
            if (text.length() > 100) throw new InvalidInputException("keyword: 100자 이하로 입력해 주세요.");
            pattern = "%" + text.toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        }
        return new AuditLogQuery(category == null || category.equals("ALL") ? null : category, pattern,
                start.atStartOfDay(), end.plusDays(1).atStartOfDay(), PageQuery.parse(page, size));
    }

    private static LocalDate date(String field, String value) {
        try {
            if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw new DateTimeParseException("format", value, 0);
            LocalDate date = LocalDate.parse(value);
            if (date.getYear() < 1000 || !date.isBefore(LocalDate.of(9999, 12, 31))) throw new DateTimeParseException("range", value, 0);
            return date;
        } catch (DateTimeParseException exception) {
            throw new InvalidInputException(field + ": 조회 가능한 ISO 날짜를 입력해 주세요.");
        }
    }
}
