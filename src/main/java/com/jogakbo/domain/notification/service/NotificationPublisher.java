package com.jogakbo.domain.notification.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

@Service
@RequiredArgsConstructor
public class NotificationPublisher {
    private final MemberAccess members;
    private final NotificationRepository notifications;
    private final ApplicationEventPublisher events;

    @Transactional
    public Long publish(Long memberId, Notice notice, Function<String, Text> render) {
        String language = members.findUser(memberId).getPreferredLanguage();
        Text text = Objects.requireNonNull(render.apply(language));
        Notification notification = notifications.save(new Notification(memberId, notice.type(), text.title(),
                text.body(), notice.targetType(), notice.targetId()));
        Map<String, String> data = new HashMap<>();
        data.put("notificationId", notification.getId().toString());
        data.put("type", notice.type().name());
        if (notice.targetType() != null) {
            data.put("targetType", notice.targetType().name());
            data.put("targetId", notice.targetId().toString());
        }
        events.publishEvent(new PushRequested(memberId, notification.getId(), notice.preference(), notice.artistId(),
                new PushSender.Message(text.title(), text.body(), Map.copyOf(data))));
        return notification.getId();
    }

    public enum PushPreference {
        GENERAL, PAYMENT, DEADLINE, NEW_PROJECT, PRODUCTION_UPDATE, PARTICIPANT_UPDATE, MARKETING
    }

    public record Notice(Notification.Type type, Notification.TargetType targetType, Long targetId,
                         PushPreference preference, Long artistId) {
        public Notice {
            Objects.requireNonNull(type);
            Objects.requireNonNull(preference);
            PushPreference required = switch (type) {
                case PAYMENT_REQUEST -> PushPreference.PAYMENT;
                case NEW_PROJECT -> PushPreference.NEW_PROJECT;
                case PROJECT_DEPARTED -> PushPreference.PARTICIPANT_UPDATE;
                case ARTIST_UPDATE -> preference == PushPreference.PARTICIPANT_UPDATE
                        ? preference : PushPreference.PRODUCTION_UPDATE;
                default -> preference;
            };
            if (preference != required) {
                throw new IllegalArgumentException("알림 유형에 맞는 발송 설정이 필요합니다.");
            }
            if ((targetType == null) != (targetId == null) || (targetId != null && targetId <= 0)) {
                throw new IllegalArgumentException("알림 이동 대상에는 유형과 양수 ID가 함께 필요합니다.");
            }
            if ((preference == PushPreference.NEW_PROJECT || preference == PushPreference.PRODUCTION_UPDATE)
                    && (artistId == null || artistId <= 0)) {
                throw new IllegalArgumentException("작가 소식 알림에는 작가 ID가 필요합니다.");
            }
        }
    }

    public record Text(String title, String body) {
        public Text {
            if (title == null || title.isBlank() || title.length() > 200 || (body != null && body.length() > 500)) {
                throw new IllegalArgumentException("알림 제목은 1~200자, 본문은 최대 500자여야 합니다.");
            }
        }
    }

    record PushRequested(Long memberId, Long notificationId, PushPreference preference,
                         Long artistId, PushSender.Message message) {
    }
}
