package com.jogakbo.domain.report.service;

import com.jogakbo.domain.notification.service.NotificationPublisher.Text;
import com.jogakbo.domain.report.entity.ReportAction;

final class ModerationMessages {
    private ModerationMessages() {}

    static Text result(ReportAction action, String language) {
        int index = switch (action) {
            case NO_ISSUE -> 0;
            case WARN_ARTIST -> 1;
            case REVOKE_VERIFICATION -> 2;
            case HIDE_CONTENT -> 3;
            case TAKE_DOWN_PROJECT -> 4;
        };
        return switch (language) {
            case "en" -> new Text("Report result", new String[]{"The review found no issue requiring action.", "An artist warning was issued.",
                    "Artist verification was revoked.", "The reported content was hidden.", "The reported project was taken down."}[index]);
            case "ja" -> new Text("通報の処理結果", new String[]{"確認の結果、対応が必要な問題は認められませんでした。", "作家への警告が確定しました。",
                    "作家認証が解除されました。", "通報された投稿を非表示にしました。", "通報された共同制作を取り下げました。"}[index]);
            case "fil" -> new Text("Resulta ng ulat", new String[]{"Walang nakitang isyung nangangailangan ng aksyon.", "Nagbigay ng babala sa artist.",
                    "Binawi ang beripikasyon ng artist.", "Itinago ang iniulat na nilalaman.", "Ibinaba ang iniulat na proyekto."}[index]);
            default -> new Text("신고 처리 결과", new String[]{"검토 결과 조치가 필요한 문제를 확인하지 못했습니다.", "검토 결과 작가 경고 조치가 확정되었습니다.",
                    "검토 결과 작가 인증 해제 조치가 확정되었습니다.", "검토 결과 신고된 글을 숨겼습니다.", "검토 결과 신고된 공동제작을 내렸습니다."}[index]);
        };
    }

    static Text artist(boolean revoked, String reason, String language) {
        String title;
        String prefix;
        switch (language) {
            case "en" -> { title = "Moderation notice"; prefix = revoked ? "Your verification and artist access were revoked. Ongoing projects were taken down. " : "An artist warning was issued. "; }
            case "ja" -> { title = "運営からのお知らせ"; prefix = revoked ? "作家認証と作家モードの利用が停止され、進行中の共同制作が取り下げられました。 " : "作家への警告が確定しました。 "; }
            case "fil" -> { title = "Abiso ng moderasyon"; prefix = revoked ? "Binawi ang beripikasyon at artist access. Ibinaba ang mga kasalukuyang proyekto. " : "Nagbigay ng babala sa artist. "; }
            default -> { title = "운영 조치 안내"; prefix = revoked ? "작가 인증이 해제되어 작가모드가 차단되고 진행 중인 공동제작이 내려갔습니다. " : "작가 경고 조치가 확정되었습니다. "; }
        }
        String body = prefix + reason;
        return new Text(title, body.length() <= 500 ? body : body.substring(0, 500));
    }

    static Text artistProjectTakenDown(String reason, String language) {
        String title;
        String prefix;
        switch (language) {
            case "en" -> { title = "Project taken down"; prefix = "An operator took down your project. Reason: "; }
            case "ja" -> { title = "共同制作の取り下げ"; prefix = "運営により共同制作が取り下げられました。理由: "; }
            case "fil" -> { title = "Ibinaba ang proyekto"; prefix = "Ibinaba ng operator ang iyong proyekto. Dahilan: "; }
            default -> { title = "공동제작 내림 안내"; prefix = "운영팀이 공동제작을 내렸어요. 사유: "; }
        }
        String body = prefix + reason;
        return new Text(title, body.length() <= 500 ? body : body.substring(0, 500));
    }

    static Text project(String language) {
        return switch (language) {
            case "en" -> new Text("Project moderation notice", "A project you joined was taken down. Payment records are preserved. Refund eligibility policy is pending.");
            case "ja" -> new Text("共同制作の運営措置", "参加した共同制作が取り下げられました。決済記録は保持され、返金対象の方針を確認中です。");
            case "fil" -> new Text("Abiso tungkol sa proyekto", "Ibinaba ang proyektong sinalihan mo. Napanatili ang mga tala ng bayad. Hinihintay ang patakaran sa refund.");
            default -> new Text("공동제작 운영 조치 안내", "참여한 공동제작이 내려갔습니다. 결제 내역은 보존되며 환불 대상 정책을 확인 중입니다.");
        };
    }
}
