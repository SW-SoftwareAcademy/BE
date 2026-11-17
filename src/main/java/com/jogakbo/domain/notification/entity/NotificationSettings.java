package com.jogakbo.domain.notification.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.Getter;
import org.hibernate.annotations.ColumnDefault;

import java.time.LocalDateTime;

@Getter
@Embeddable
public class NotificationSettings {
    @Column(nullable = false)
    @ColumnDefault("true")
    private boolean paymentAlert = true;

    @Column(nullable = false)
    @ColumnDefault("true")
    private boolean deadlineAlert = true;

    @Column(nullable = false)
    @ColumnDefault("true")
    private boolean newProjectAlert = true;

    @Column(nullable = false)
    @ColumnDefault("true")
    private boolean productionUpdateAlert = true;

    private LocalDateTime marketingAgreedAt;
    private LocalDateTime marketingWithdrawnAt;


    public void update(Boolean paymentAlert, Boolean deadlineAlert, Boolean newProjectAlert,
                       Boolean productionUpdateAlert, Boolean marketingAlert, boolean currentMarketingAlert, LocalDateTime now) {
        if (paymentAlert != null) {
            this.paymentAlert = paymentAlert;
        }
        if (deadlineAlert != null) {
            this.deadlineAlert = deadlineAlert;
        }
        if (newProjectAlert != null) {
            this.newProjectAlert = newProjectAlert;
        }
        if (productionUpdateAlert != null) {
            this.productionUpdateAlert = productionUpdateAlert;
        }
        if (marketingAlert != null && marketingAlert != currentMarketingAlert) {
            marketingAgreedAt = marketingAlert ? now : null;
            if (!marketingAlert) {
                marketingWithdrawnAt = now;
            }
        }
    }
}
