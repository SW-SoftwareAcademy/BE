package com.jogakbo.domain.participation.service;

import com.jogakbo.domain.notification.service.NotificationPublisher;

/** 환불 팬 알림 문구(ko/en/ja/fil). */
final class RefundMessages {
    private RefundMessages() {}

    static NotificationPublisher.Text text(String lang, String event) {
        return switch (event) {
            case "COMPLETED" -> switch (lang) {
                case "en" -> new NotificationPublisher.Text("Your refund is complete", "We refunded the full amount you paid.");
                case "ja" -> new NotificationPublisher.Text("返金が完了しました", "お支払いいただいた全額を返金しました。");
                case "fil" -> new NotificationPublisher.Text("Tapos na ang refund", "Ibinalik namin ang buong halagang binayaran mo.");
                default -> new NotificationPublisher.Text("환불이 완료됐어요", "결제한 금액 전액을 환불했어요.");
            };
            case "ACCOUNT_REQUEST" -> switch (lang) {
                case "en" -> new NotificationPublisher.Text("Enter a refund account",
                        "We could not refund your card. Enter a bank account on your ticket to receive the refund.");
                case "ja" -> new NotificationPublisher.Text("返金口座を入力してください",
                        "カードへの返金ができませんでした。搭乗券で返金を受け取る口座を入力してください。");
                case "fil" -> new NotificationPublisher.Text("Ilagay ang refund account",
                        "Hindi namin ma-refund ang iyong card. Maglagay ng bank account sa iyong ticket para sa refund.");
                default -> new NotificationPublisher.Text("환불받을 계좌를 입력해 주세요",
                        "카드로 환불하지 못했어요. 뱃표에서 환불받을 계좌를 입력해 주세요.");
            };
            default -> switch (lang) {
                case "en" -> new NotificationPublisher.Text("Your refund was sent", "We transferred the full amount to your bank account.");
                case "ja" -> new NotificationPublisher.Text("返金を振り込みました", "ご指定の口座へ全額を振り込みました。");
                case "fil" -> new NotificationPublisher.Text("Naipadala na ang refund", "Inilipat namin ang buong halaga sa iyong bank account.");
                default -> new NotificationPublisher.Text("환불 금액을 보냈어요", "입력한 계좌로 결제 금액 전액을 보냈어요.");
            };
        };
    }
}
