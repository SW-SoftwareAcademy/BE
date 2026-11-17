package com.jogakbo.domain.notification.dto.response;

import com.jogakbo.domain.notification.entity.NotificationSettings;

import java.time.LocalDateTime;

public record NotificationSettingsResponse(boolean paymentAlert, boolean deadlineAlert, boolean newProjectAlert,
                                           boolean productionUpdateAlert, boolean marketingAlert,
                                           LocalDateTime marketingAgreedAt) {
    public static NotificationSettingsResponse from(NotificationSettings settings, LocalDateTime marketingAgreedAt) {
        return new NotificationSettingsResponse(settings.isPaymentAlert(), settings.isDeadlineAlert(),
                settings.isNewProjectAlert(), settings.isProductionUpdateAlert(), marketingAgreedAt != null, marketingAgreedAt);
    }
}
