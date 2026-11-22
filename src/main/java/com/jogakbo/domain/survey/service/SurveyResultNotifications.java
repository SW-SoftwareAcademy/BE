package com.jogakbo.domain.survey.service;

import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.service.NotificationPublisher;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.survey.entity.Survey;
import com.jogakbo.domain.survey.repository.SurveyResponseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
@RequiredArgsConstructor
public class SurveyResultNotifications {
    private final SurveyResponseRepository responses;
    private final NotificationPublisher notifications;

    public Set<Long> projectOpened(Survey survey, Project project, Long alreadyNotifiedMemberId) {
        var recipients = responses.findActiveRespondents(survey.getId()).stream().map(Member::getId)
                .filter(id -> !id.equals(alreadyNotifiedMemberId)).toList();
        var notice = new NotificationPublisher.Notice(Notification.Type.PROJECT_OPENED, Notification.TargetType.PROJECT,
                project.getId(), NotificationPublisher.PushPreference.GENERAL, null);
        recipients.forEach(memberId -> notifications.publish(memberId, notice,
                language -> new NotificationPublisher.Text(switch (language) {
                    case "en" -> "A survey you answered is now a project";
                    case "ja" -> "回答した需要調査が共同制作になりました";
                    case "fil" -> "Bukas na ang proyektong sinagutan mo sa survey";
                    default -> "응답한 수요조사가 공동제작으로 열렸어요";
                }, project.getTitle())));
        return Set.copyOf(recipients);
    }

    long surveyCancelled(Survey survey) {
        var recipients = responses.findActiveRespondents(survey.getId());
        var notice = new NotificationPublisher.Notice(Notification.Type.SURVEY_RESULT, Notification.TargetType.SURVEY,
                survey.getId(), NotificationPublisher.PushPreference.GENERAL, null);
        recipients.forEach(member -> notifications.publish(member.getId(), notice,
                language -> new NotificationPublisher.Text(switch (language) {
                    case "en" -> "A survey you answered will not proceed";
                    case "ja" -> "回答した需要調査は共同制作に進みません";
                    case "fil" -> "Hindi magpapatuloy ang survey na sinagutan mo";
                    default -> "응답한 수요조사를 진행하지 않아요";
                }, survey.getTitle())));
        return recipients.size();
    }
}
