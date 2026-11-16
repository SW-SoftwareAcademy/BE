package com.jogakbo.domain.notification.repository;

import com.jogakbo.domain.notification.entity.NotificationSettings;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationSettingsRepository extends JpaRepository<NotificationSettings, Long> {
}
