package com.jogakbo.domain.goodsanalysis.engine;

import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

/**
 * 정답 구현(data-processor/reference, Python)과 같은 숫자·JSON 표기를 만든다.
 * GPT에 넘기는 문자열과 점검 문구가 Python과 글자 하나까지 같아야 검증·비교가 맞는다.
 */
public final class PyFormat {
    private PyFormat() {}

    /** Python round(x, places): 실제 이진 값을 기준으로 반올림하고, 정확히 중간이면 짝수 쪽. */
    public static double round(double value, int places) {
        return new BigDecimal(value).setScale(places, RoundingMode.HALF_EVEN).doubleValue();
    }

    /** Python repr: 실수는 가장 짧은 표기(28.0, 29.7), 정수는 그대로. */
    public static String repr(Number n) {
        if (n instanceof Double || n instanceof Float) return Double.toString(n.doubleValue());
        return Long.toString(n.longValue());
    }

    /** f"{d:+}" */
    public static String signed(double d) {
        return (d >= 0 ? "+" : "") + Double.toString(d);
    }

    public static Number number(JsonNode node) {
        return node.isIntegralNumber() ? (Number) node.longValue() : (Number) node.doubleValue();
    }

    /** json.dumps(value, ensure_ascii=False): 구분자 ", "와 ": ", 키 순서는 넣은 순서. */
    public static String dumps(Object value) {
        StringBuilder sb = new StringBuilder();
        write(sb, value);
        return sb.toString();
    }

    private static void write(StringBuilder sb, Object v) {
        if (v == null) {
            sb.append("null");
        } else if (v instanceof String s) {
            string(sb, s);
        } else if (v instanceof Boolean b) {
            sb.append(b ? "true" : "false");
        } else if (v instanceof Number n) {
            sb.append(repr(n));
        } else if (v instanceof Map<?, ?> m) {
            sb.append('{');
            boolean first = true;
            for (var e : m.entrySet()) {
                if (!first) sb.append(", ");
                first = false;
                string(sb, String.valueOf(e.getKey()));
                sb.append(": ");
                write(sb, e.getValue());
            }
            sb.append('}');
        } else if (v instanceof List<?> l) {
            sb.append('[');
            for (int i = 0; i < l.size(); i++) {
                if (i > 0) sb.append(", ");
                write(sb, l.get(i));
            }
            sb.append(']');
        } else {
            throw new IllegalArgumentException("Unsupported JSON value: " + v.getClass());
        }
    }

    private static void string(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        sb.append('"');
    }
}
