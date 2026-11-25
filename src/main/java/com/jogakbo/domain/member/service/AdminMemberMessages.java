package com.jogakbo.domain.member.service;

import com.jogakbo.domain.member.entity.MemberSanction;
import com.jogakbo.domain.notification.service.NotificationPublisher.Text;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** 계정 정지 안내. 관리자가 입력한 사유는 번역하지 않고 그대로 전달한다. */
final class AdminMemberMessages {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private AdminMemberMessages() {}

    static Text suspended(MemberSanction.Duration duration, LocalDateTime until, String reason, String language) {
        String[] raw = raw(duration, until, reason, language);
        return new Text(raw[0], raw[1].length() <= 500 ? raw[1] : raw[1].substring(0, 500));
    }

    private static String[] raw(MemberSanction.Duration duration, LocalDateTime until, String reason, String language) {
        String period = period(duration, until, language);
        return switch (language) {
            case "en" -> new String[]{"Account suspended", "Your account is suspended " + period + ". Reason: " + reason};
            case "ja" -> new String[]{"アカウント停止のお知らせ", "アカウントが停止されました（" + period + "）。理由: " + reason};
            case "fil" -> new String[]{"Na-suspend ang account", "Na-suspend ang iyong account " + period + ". Dahilan: " + reason};
            default -> new String[]{"계정 정지 안내", "계정이 정지되었어요(" + period + "). 사유: " + reason};
        };
    }

    record Mail(String subject, String body) {}

    static Mail suspendedEmail(MemberSanction.Duration duration, LocalDateTime until, String reason, String language) {
        String[] text = raw(duration, until, reason, language);
        String footer = switch (language) {
            case "en" -> "\n\nYou cannot sign in during the suspension. Please contact JOGAKBO support if you have questions.";
            case "ja" -> "\n\n停止期間中はログインできません。ご不明な点は JOGAKBO サポートまでお問い合わせください。";
            case "fil" -> "\n\nHindi ka makakapag-sign in habang naka-suspend. Makipag-ugnayan sa JOGAKBO support kung may tanong.";
            default -> "\n\n정지 기간에는 로그인할 수 없어요. 궁금한 점은 조각보 고객센터로 문의해 주세요.";
        };
        return new Mail("[JOGAKBO] " + text[0], text[1] + footer);
    }

    private static String period(MemberSanction.Duration duration, LocalDateTime until, String language) {
        if (duration == MemberSanction.Duration.INDEFINITE || until == null) {
            return switch (language) {
                case "en" -> "until further notice";
                case "ja" -> "期限なし";
                case "fil" -> "hanggang may abiso";
                default -> "해제 시까지";
            };
        }
        String end = until.format(TIME);
        return switch (language) {
            case "en" -> "until " + end + " (KST)";
            case "ja" -> end + "（韓国時間）まで";
            case "fil" -> "hanggang " + end + " (KST)";
            default -> end + "까지";
        };
    }
}
