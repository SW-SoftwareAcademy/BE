package com.jogakbo.domain.notification.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;

import java.time.LocalDateTime;

@Getter
@Entity
@Table(name = "notification_settings")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotificationSettings {
    @Id
    private Long memberId;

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

    public NotificationSettings(Long memberId, LocalDateTime signupMarketingAgreedAt) {
        this.memberId = memberId;
        this.marketingAgreedAt = signupMarketingAgreedAt;
    }

    public boolean isMarketingAlert() {
        return marketingAgreedAt != null;
    }

    public void update(Boolean paymentAlert, Boolean deadlineAlert, Boolean newProjectAlert,
                       Boolean productionUpdateAlert, Boolean marketingAlert, LocalDateTime now) {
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
        if (marketingAlert != null && marketingAlert != isMarketingAlert()) {
            marketingAgreedAt = marketingAlert ? now : null;
            if (!marketingAlert) {
                marketingWithdrawnAt = now;
            }
        }
    }
}
