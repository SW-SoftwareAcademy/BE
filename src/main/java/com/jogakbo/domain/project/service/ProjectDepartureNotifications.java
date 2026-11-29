package com.jogakbo.domain.project.service;

import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.service.NotificationPublisher;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.project.entity.Project;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashSet;

@Component
@RequiredArgsConstructor
public class ProjectDepartureNotifications {
    private final ParticipationRepository tickets;
    private final MemberRepository members;
    private final NotificationPublisher notifications;

    /** 프로젝트 잠금을 잡은 제작 완료 트랜잭션에서 한 번만 호출한다. 저장 실패 시 출항도 롤백한다. */
    public void publish(Project project) {
        var notified = new HashSet<Long>();
        for (var ticket : tickets.findPaidShipmentTickets(project.getId())) {
            if (!notified.add(ticket.getMemberId())) continue;
            members.findById(ticket.getMemberId())
                    .filter(member -> member.getRole() == MemberRole.USER && member.getStatus() == MemberStatus.ACTIVE)
                    .ifPresent(member -> notifications.publish(member.getId(), new NotificationPublisher.Notice(
                            Notification.Type.PROJECT_DEPARTED, Notification.TargetType.PARTICIPATION, ticket.getId(),
                            NotificationPublisher.PushPreference.PARTICIPANT_UPDATE, null), language ->
                            new NotificationPublisher.Text(switch (language) {
                                case "en" -> "Your boat has departed";
                                case "ja" -> "共同制作の船が出航しました";
                                case "fil" -> "Umalis na ang iyong bangka";
                                default -> "나룻배가 출항했어요";
                            }, project.getTitle())));
        }
    }
}
