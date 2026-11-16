package com.jogakbo.domain.notification.service;

import com.jogakbo.domain.artist.entity.ArtistFollow;
import com.jogakbo.domain.artist.repository.ArtistFollowRepository;
import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.notification.entity.NotificationSettings;
import com.jogakbo.domain.notification.repository.PushDeviceRepository;
import com.jogakbo.domain.notification.service.NotificationPublisher.PushRequested;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

@Slf4j
@Component
class NotificationPushDelivery {
    private final PushDeviceRepository devices;
    private final NotificationSettingsService settings;
    private final ArtistFollowRepository follows;
    private final SessionService sessions;
    private final ObjectProvider<PushSender> senderProvider;
    private final TaskExecutor executor;
    private final TransactionTemplate transaction;

    NotificationPushDelivery(PushDeviceRepository devices, NotificationSettingsService settings,
                             ArtistFollowRepository follows, SessionService sessions,
                             ObjectProvider<PushSender> senderProvider, PlatformTransactionManager manager,
                             @Qualifier("notificationPushExecutor") TaskExecutor executor) {
        this.devices = devices;
        this.settings = settings;
        this.follows = follows;
        this.sessions = sessions;
        this.senderProvider = senderProvider;
        this.executor = executor;
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @TransactionalEventListener
    public void deliver(PushRequested event) {
        PushSender sender = senderProvider.getIfAvailable();
        if (sender == null) {
            return;
        }
        try {
            executor.execute(() -> sendToDevices(sender, event));
        } catch (TaskRejectedException exception) {
            log.warn("푸시 발송 작업을 접수하지 못했습니다. 알림 ID {}", event.notificationId());
        }
    }

    private void sendToDevices(PushSender sender, PushRequested event) {
        List<Long> deviceIds;
        try {
            deviceIds = transaction.execute(status -> devices.findRegisteredDeviceIds(event.memberId()));
        } catch (RuntimeException exception) {
            log.warn("푸시 발송 대상 조회 실패, 알림 ID {}", event.notificationId());
            return;
        }
        for (Long deviceId : deviceIds) {
            try {
                transaction.executeWithoutResult(status -> sendToDevice(sender, event, deviceId));
            } catch (RuntimeException exception) {
                log.warn("푸시 발송 처리 실패, 알림 ID {}, 기기 행 ID {}", event.notificationId(), deviceId);
            }
        }
    }

    private void sendToDevice(PushSender sender, PushRequested event, Long deviceId) {
        // Match the current owner again under a row lock before using its token.
        devices.lockRegisteredDevice(deviceId, event.memberId()).ifPresent(device -> {
            if (!sessions.isActive(device.getSessionId(), event.memberId(), MemberRole.USER.name())
                    || !allowsPush(event)) {
                return;
            }
            switch (sender.send(device.getPushToken(), event.message())) {
                case SENT -> { }
                case UNREGISTERED -> devices.delete(device);
                case FAILED -> log.warn("FCM이 발송을 완료하지 못했습니다. 알림 ID {}, 기기 행 ID {}",
                        event.notificationId(), deviceId);
            }
        });
    }

    private boolean allowsPush(PushRequested event) {
        NotificationSettings preferences = settings.findOrDefault(event.memberId());
        return switch (event.preference()) {
            case GENERAL -> true;
            case PAYMENT -> preferences.isPaymentAlert();
            case DEADLINE -> preferences.isDeadlineAlert();
            case MARKETING -> preferences.isMarketingAlert();
            case NEW_PROJECT -> preferences.isNewProjectAlert()
                    && follows.findByMemberIdAndArtistId(event.memberId(), event.artistId())
                            .map(ArtistFollow::isNotifyNewProject).orElse(false);
            case PRODUCTION_UPDATE -> preferences.isProductionUpdateAlert()
                    && follows.findByMemberIdAndArtistId(event.memberId(), event.artistId())
                            .map(ArtistFollow::isNotifyProductionUpdate).orElse(false);
        };
    }
}
