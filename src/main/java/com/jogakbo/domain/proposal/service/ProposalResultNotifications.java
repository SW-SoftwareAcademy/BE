package com.jogakbo.domain.proposal.service;

import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.service.NotificationPublisher;
import com.jogakbo.domain.proposal.entity.GoodsProposal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ProposalResultNotifications {
    private final NotificationPublisher notifications;

    public Long publish(GoodsProposal proposal) {
        var member = proposal.getMember();
        if (member.getStatus() != MemberStatus.ACTIVE || member.getRole() != MemberRole.USER) return null;
        boolean declined = proposal.getStatus() == GoodsProposal.Status.DECLINED;
        var notice = new NotificationPublisher.Notice(Notification.Type.PROPOSAL_RESULT, Notification.TargetType.PROPOSAL,
                proposal.getId(), NotificationPublisher.PushPreference.GENERAL, null);
        notifications.publish(member.getId(), notice, language -> new NotificationPublisher.Text(switch (language) {
            case "en" -> declined ? "Your goods proposal won't proceed this time" : "There is a result for your goods proposal";
            case "ja" -> declined ? "今回はグッズの提案を見送ります" : "グッズの提案に結果が届きました";
            case "fil" -> declined ? "Hindi muna itutuloy ang mungkahi mo" : "May resulta na ang mungkahi mo";
            default -> declined ? "굿즈 제안은 이번엔 어려워요" : "굿즈 제안의 결과가 나왔어요";
        }, null));
        return member.getId();
    }
}
