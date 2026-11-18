package com.jogakbo.global.common;

import com.jogakbo.global.exception.InvalidInputException;
import org.springframework.data.domain.PageRequest;

public final class PageQuery {
    private PageQuery() {}

    public static PageRequest parse(String page, String size) {
        return parse(page, size, 100);
    }

    public static PageRequest parse(String page, String size, int maximumSize) {
        int pageNumber = parseNumber("page", page, 0, Integer.MAX_VALUE);
        int pageSize = parseNumber("size", size, 1, maximumSize);
        if ((long) pageNumber * pageSize > Integer.MAX_VALUE) {
            throw new InvalidInputException("page: 조회할 수 있는 범위를 벗어났습니다.");
        }
        return PageRequest.of(pageNumber, pageSize);
    }

    private static int parseNumber(String field, String value, int minimum, int maximum) {
        try {
            int number = Integer.parseInt(value);
            if (number >= minimum && number <= maximum) {
                return number;
            }
        } catch (NumberFormatException ignored) {
            // 숫자가 아닌 값도 범위와 같은 입력 오류로 처리합니다.
        }
        throw new InvalidInputException(field + ": " + minimum + " 이상 " + maximum + " 이하로 입력해 주세요.");
    }
}
