package com.jogakbo.domain.notification.service;

import com.jogakbo.domain.notification.entity.ArtistOperationNotice;
import com.jogakbo.domain.notification.service.NotificationPublisher.Text;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;

import java.time.LocalDateTime;

/** 작가 운영 알림의 재확인 상태와 문구. 해소 판정은 공동제작의 현재 상태만으로 계산하며 저장하지 않는다. */
public final class ArtistOperationNotices {
    private ArtistOperationNotices() {}

    public static String followUpStatus(ArtistOperationNotice notice, Project project, LocalDateTime now) {
        if (notice.getFollowUpDueAt() == null) return null;
        boolean resolved = switch (notice.getType()) {
            case SHIPMENT_DELAY -> project.getStatus() != ProjectStatus.PRODUCTION;
            case PAYMENT_SHORTFALL -> project.getStatus() != ProjectStatus.PAYMENT || project.getPaymentCompletedAt() != null;
            case CUSTOM -> true;
        };
        if (resolved) return "RESOLVED";
        return now.isBefore(notice.getFollowUpDueAt()) ? "PENDING" : "DUE";
    }

    static Text text(ArtistOperationNotice.Type type, String content, String language) {
        String label = switch (language) {
            case "en" -> switch (type) {
                case SHIPMENT_DELAY -> "Shipping delay";
                case PAYMENT_SHORTFALL -> "Payment shortfall";
                case CUSTOM -> "Notice";
            };
            case "ja" -> switch (type) {
                case SHIPMENT_DELAY -> "発送の遅れ";
                case PAYMENT_SHORTFALL -> "決済不足のご案内";
                case CUSTOM -> "お知らせ";
            };
            case "fil" -> switch (type) {
                case SHIPMENT_DELAY -> "Pagkaantala ng pagpapadala";
                case PAYMENT_SHORTFALL -> "Kulang na bayad";
                case CUSTOM -> "Abiso";
            };
            default -> switch (type) {
                case SHIPMENT_DELAY -> "발송 지연 · 송장 입력 요청";
                case PAYMENT_SHORTFALL -> "결제 미달 안내";
                case CUSTOM -> "운영 안내";
            };
        };
        String prefix = switch (language) {
            case "en" -> "JOGAKBO operations · ";
            case "ja" -> "JOGAKBO運営 · ";
            case "fil" -> "JOGAKBO operations · ";
            default -> "조각보 운영팀 · ";
        };
        return new Text(prefix + label, content);
    }
}
