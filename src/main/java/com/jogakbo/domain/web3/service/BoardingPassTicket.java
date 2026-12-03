package com.jogakbo.domain.web3.service;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * 대표 이미지가 없는 공동제작의 탑승권 그림. Web3 시연 서버(demo-server/src/escrow/pass.ts)와 같은
 * 세로 탑승권(540x960)을 SVG data URI 로 만든다.
 */
final class BoardingPassTicket {
    private static final String OUTLINE = "M504 0C523.882 0 540 16.118 540 36V648C530.059 648 522 656.059 522 666C522 675.941 "
            + "530.059 684 540 684V924C540 943.882 523.882 960 504 960H36C16.118 960 0 943.882 0 924V684C9.941 684 18 675.941 18 666"
            + "C18 656.059 9.941 648 0 648V36C0 16.118 16.118 0 36 0H504Z";
    private static final String FONT = "font-family=\"'Noto Sans KR', 'Apple SD Gothic Neo', sans-serif\"";

    private BoardingPassTicket() {}

    record Data(String number, String status, String title, String artistName, String departedAt, Long passengers) {}

    static String image(Data data) {
        var svg = new StringBuilder()
                .append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"540\" height=\"960\" viewBox=\"0 0 540 960\">")
                .append("<defs><clipPath id=\"card\"><path d=\"").append(OUTLINE).append("\"/></clipPath></defs>")
                .append("<g clip-path=\"url(#card)\"><path d=\"").append(OUTLINE).append("\" fill=\"#FFFDF8\"/>")
                .append("<rect width=\"540\" height=\"88\" fill=\"#3F4A7C\"/>")
                .append(text(32, 56, 24, "700", "#FFFDF8", "start", "JOGAKBO · 뱃표"))
                .append(text(508, 58, 30, "700", "#FFFDF8", "end", data.number()))
                .append("<rect x=\"32\" y=\"122\" width=\"476\" height=\"400\" rx=\"24\" fill=\"#F3EEDF\"/>")
                .append(text(270, 334, 36, "700", "#E7E0D3", "middle", "JOGAKBO"))
                .append(text(32, 584, 36, "700", "#22201C", "start", data.title() == null ? "조각보 공동제작" : data.title()));
        if (data.artistName() != null) svg.append(text(32, 634, 26, "400", "#6E675D", "start", data.artistName() + " 작가"));
        svg.append("<line x1=\"32\" y1=\"670\" x2=\"508\" y2=\"670\" stroke=\"#E7E0D3\" stroke-width=\"3\" stroke-dasharray=\"8 6\"/>")
                .append(field(32, "탑승 번호", data.number()))
                .append(field(200, "출항일", data.departedAt() == null ? "-" : data.departedAt()))
                .append(field(368, "탑승 인원", data.passengers() == null ? "-" : data.passengers() + "명"))
                .append("<g transform=\"rotate(8 390 876)\"><rect x=\"300\" y=\"828\" width=\"180\" height=\"96\" rx=\"19\" fill=\"none\" stroke=\"#3F4A7C\" stroke-width=\"4\"/>")
                .append(text(390, 888, 26, "700", "#3F4A7C", "middle", data.status()))
                .append("</g></g><path d=\"").append(OUTLINE).append("\" fill=\"none\" stroke=\"#E7E0D3\" stroke-width=\"2\"/></svg>");
        return "data:image/svg+xml;base64," + Base64.getEncoder().encodeToString(svg.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static String field(int x, String label, String value) {
        return text(x, 730, 24, "500", "#6E675D", "start", label) + text(x, 772, 30, "700", "#22201C", "start", value);
    }

    private static String text(int x, int y, int size, String weight, String color, String anchor, String value) {
        return "<text x=\"%d\" y=\"%d\" %s font-size=\"%d\" font-weight=\"%s\" fill=\"%s\" text-anchor=\"%s\">%s</text>"
                .formatted(x, y, FONT, size, weight, color, anchor, escape(value));
    }

    /** XML 에 쓸 수 없는 제어 문자는 버리고 마크업 문자는 숫자 참조로 바꾼다. */
    private static String escape(String value) {
        var result = new StringBuilder();
        value.codePoints().filter(c -> c >= 0x20 && c != 0xFFFE && c != 0xFFFF && (c < 0xD800 || c > 0xDFFF)).forEach(c -> {
            if (c == '<' || c == '>' || c == '&' || c == '"' || c == '\'') result.append("&#").append(c).append(';');
            else result.appendCodePoint(c);
        });
        return result.toString();
    }
}
