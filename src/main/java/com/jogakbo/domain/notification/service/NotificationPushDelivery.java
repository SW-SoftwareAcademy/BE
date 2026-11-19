package com.jogakbo.domain.notification.service;

import com.jogakbo.domain.artist.entity.ArtistFollow;
import com.jogakbo.domain.artist.repository.ArtistFollowRepository;
import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.member.entity.Member;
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
    private final TransactionTemplate readTransaction;
    private final TransactionTemplate writeTransaction;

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
        writeTransaction = new TransactionTemplate(manager);
        writeTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        writeTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        readTransaction = new TransactionTemplate(manager, writeTransaction);
        readTransaction.setReadOnly(true);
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
            deviceIds = readTransaction.execute(status -> devices.findRegisteredDeviceIds(event.memberId()));
        } catch (RuntimeException exception) {
            log.warn("푸시 발송 대상 조회 실패, 알림 ID {}", event.notificationId());
            return;
        }
        for (Long deviceId : deviceIds) {
            try {
                sendToDevice(sender, event, deviceId);
            } catch (RuntimeException exception) {
                log.warn("푸시 발송 처리 실패, 알림 ID {}, 기기 행 ID {}", event.notificationId(), deviceId);
            }
        }
    }

    private void sendToDevice(PushSender sender, PushRequested event, Long deviceId) {
        var registration = readTransaction.execute(status -> devices.findRegisteredDevice(deviceId, event.memberId())
                .filter(device -> sessions.isActive(device.getSessionId(), event.memberId(), MemberRole.USER.name())
                        && allowsPush(event)));
        if (registration.isEmpty()) {
            return;
        }
        var device = registration.get();
        switch (sender.send(device.getPushToken(), event.message())) {
            case SENT -> { }
            case UNREGISTERED -> writeTransaction.executeWithoutResult(status ->
                    devices.deleteIfRegistrationMatches(deviceId, event.memberId(), device.getSessionId(),
                            device.getTokenKey()));
            case FAILED -> log.warn("FCM이 발송을 완료하지 못했습니다. 알림 ID {}, 기기 행 ID {}",
                    event.notificationId(), deviceId);
        }
    }

    private boolean allowsPush(PushRequested event) {
        Member member = settings.memberPreferences(event.memberId());
        NotificationSettings preferences = member.getNotificationSettings();
        return switch (event.preference()) {
            case GENERAL -> true;
            case PAYMENT -> preferences.isPaymentAlert();
            case DEADLINE -> preferences.isDeadlineAlert();
            case MARKETING -> settings.marketingAgreedAt(member) != null;
            case NEW_PROJECT -> preferences.isNewProjectAlert()
                    && follows.findByMemberIdAndArtistId(event.memberId(), event.artistId())
                            .map(ArtistFollow::isNotifyNewProject).orElse(false);
            case PRODUCTION_UPDATE -> preferences.isProductionUpdateAlert()
                    && follows.findByMemberIdAndArtistId(event.memberId(), event.artistId())
                            .map(ArtistFollow::isNotifyProductionUpdate).orElse(false);
            case PARTICIPANT_UPDATE -> preferences.isProductionUpdateAlert();
        };
    }
}
