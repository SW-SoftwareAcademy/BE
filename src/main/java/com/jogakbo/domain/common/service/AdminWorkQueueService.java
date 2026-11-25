package com.jogakbo.domain.common.service;

import com.jogakbo.domain.artist.entity.ArtistRequest;
import com.jogakbo.domain.common.dto.response.WorkQueueResponse;
import com.jogakbo.domain.common.dto.response.WorkQueueResponse.Item;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.notification.entity.ArtistOperationNotice;
import com.jogakbo.domain.notification.service.ArtistOperationNotices;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.project.dto.response.StudioProjectResponse;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.service.ProjectStudioQuery;
import com.jogakbo.domain.report.entity.Report;
import com.jogakbo.global.common.PageInfo;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 관리자 처리 대기(B01). 각 메뉴의 대기 조건을 그대로 모아 가장 오래 기다린 순으로 보여 준다. 조회만 한다.
 * 정산 대기는 카드 지급이 남은 미완료 정산을 포함한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminWorkQueueService {
    private static final int ATTENTION_LIMIT = 100;
    private static final Map<String, ArtistOperationNotice.Type> SNOOZE_BY_REASON = Map.of(
            "SHIPPING_DELAY", ArtistOperationNotice.Type.SHIPMENT_DELAY,
            "PAYMENT_INCOMPLETE_RISK", ArtistOperationNotice.Type.PAYMENT_SHORTFALL);

    private final MemberAccess access;
    private final ProjectStudioQuery studio;
    private final EntityManager em;

    public WorkQueueResponse queue(Long adminId, Pageable page) {
        access.findAdmin(adminId);
        LocalDateTime now = LocalDateTime.now();
        List<Item> items = new ArrayList<>();

        var requests = em.createQuery("""
                select r, m.nickname from ArtistRequest r, Member m
                where m.id = r.memberId and r.status = :pending order by r.createdAt asc, r.id asc
                """, Object[].class).setParameter("pending", ArtistRequest.Status.PENDING).getResultList();
        long applications = 0;
        long changes = 0;
        for (Object[] row : requests) {
            var request = (ArtistRequest) row[0];
            String name = request.getArtistName() != null ? request.getArtistName() : (String) row[1];
            if (request.getType() == ArtistRequest.Type.APPLICATION) {
                applications++;
                items.add(item("ARTIST_APPLICATION", request.getId(), null, "작가 신청 심사 · " + name, name, request.getCreatedAt(), now));
            } else {
                changes++;
                String label = request.getType() == ArtistRequest.Type.NAME_CHANGE ? "활동명 변경 · " : "SNS 변경 · ";
                items.add(item("ARTIST_CHANGE", request.getId(), request.getType().name(), label + name, name, request.getCreatedAt(), now));
            }
        }

        var reportRows = em.createQuery("""
                select t.targetType, t.targetId, t.title, min(r.createdAt), count(r) from Report r join r.target t
                where r.status = :received group by t.targetType, t.targetId, t.title
                """, Object[].class).setParameter("received", Report.Status.RECEIVED).getResultList();
        for (Object[] row : reportRows) {
            items.add(item("REPORT", (Long) row[1], row[0].toString(), "신고 " + row[4] + "건 · " + row[2], (String) row[2],
                    (LocalDateTime) row[3], now));
        }

        var payments = em.createQuery("""
                select pay, p.project.title from ParticipationPayment pay, Participation p
                where pay.participationId = p.id and pay.lastFailureCode in :codes and pay.status not in :closed
                """, Object[].class)
                .setParameter("codes", List.of(ParticipationPayment.CARD_APPROVAL_REVIEW, ParticipationPayment.CARD_CANCELLATION_PENDING))
                .setParameter("closed", List.of(ParticipationPayment.Status.PAID, ParticipationPayment.Status.REFUNDED))
                .getResultList();
        for (Object[] row : payments) {
            var payment = (ParticipationPayment) row[0];
            items.add(item("PAYMENT_ISSUE", payment.getId(), payment.getLastFailureCode(),
                    "카드 결제 확인 필요 · " + row[1], (String) row[1],
                    payment.getLastFailedAt() != null ? payment.getLastFailedAt() : payment.getUpdatedAt(), now));
        }

        var refundWorks = em.createQuery("""
                select w.projectId, p.title, w.createdAt from ModerationRefundWork w, Project p
                where p.id = w.projectId and w.status = 'POLICY_PENDING'
                """, Object[].class).getResultList();
        for (Object[] row : refundWorks) {
            items.add(item("REFUND_POLICY_PENDING", (Long) row[0], null, "내림 환불 범위 확인 · " + row[1], (String) row[1],
                    (LocalDateTime) row[2], now));
        }

        var refundRows = em.createQuery("""
                select r, p.title from PaymentRefund r, Project p
                where p.id = r.projectId and r.status in ('ACTION_REQUIRED', 'ACCOUNT_SUBMITTED')
                """, Object[].class).getResultList();
        for (Object[] row : refundRows) {
            var refund = (com.jogakbo.domain.participation.entity.PaymentRefund) row[0];
            String label = refund.status() == com.jogakbo.domain.participation.entity.PaymentRefund.Status.ACCOUNT_SUBMITTED
                    ? "환불 계좌 이체 · " : "환불 처리 필요 · ";
            items.add(item("REFUND_ACTION_REQUIRED", refund.getPaymentId(), refund.getStatus(), label + row[1], (String) row[1],
                    refund.getUpdatedAt(), now));
        }

        long projectWarnings = 0;
        var attention = studio.adminList(adminId, "", ProjectStudioQuery.State.ALL, true, PageRequest.of(0, ATTENTION_LIMIT)).content();
        var attentionIds = attention.stream().map(StudioProjectResponse.Item::id).toList();
        Map<Long, Project> projects = attentionIds.isEmpty() ? Map.of()
                : em.createQuery("select p from Project p where p.id in :ids", Project.class).setParameter("ids", attentionIds)
                .getResultStream().collect(Collectors.toMap(Project::getId, Function.identity()));
        Map<Long, List<ArtistOperationNotice>> notices = attentionIds.isEmpty() ? Map.of()
                : em.createQuery("select n from ArtistOperationNotice n where n.projectId in :ids and n.followUpDueAt is not null",
                        ArtistOperationNotice.class).setParameter("ids", attentionIds).getResultStream()
                .collect(Collectors.groupingBy(ArtistOperationNotice::getProjectId));
        for (var row : attention) {
            String reason = row.attentionReasons() == null || row.attentionReasons().isEmpty() ? null : row.attentionReasons().getFirst();
            Project project = projects.get(row.id());
            if (project == null || snoozed(reason, project, notices.getOrDefault(row.id(), List.of()), now)) continue;
            projectWarnings++;
            LocalDateTime since = "SHIPPING_DELAY".equals(reason) && project.getExpectedShippingDate() != null
                    ? project.getExpectedShippingDate().plusDays(1).atStartOfDay() : project.getUpdatedAt();
            items.add(item("PROJECT_WARNING", row.id(), reason, label(reason) + " · " + row.title(), row.title(), since, now));
        }

        var settlements = em.createQuery("select s from Settlement s where s.status<>:done and s.cardNet>0",
                        com.jogakbo.domain.settlement.entity.Settlement.class)
                .setParameter("done", com.jogakbo.domain.settlement.entity.Settlement.Status.COMPLETED).getResultList();
        for (var s : settlements) {
            items.add(item("SETTLEMENT", s.getId(), s.getStatus().name(), "정산 대기 · " + s.getProjectId(),
                    "정산 " + s.getId(), s.getAllCountriesShippedAt(), now));
        }
        var inquiries = em.createQuery("select i from SupportInquiry i where i.status=:waiting",
                        com.jogakbo.domain.support.entity.SupportInquiry.class)
                .setParameter("waiting", com.jogakbo.domain.support.entity.SupportInquiry.Status.WAITING).getResultList();
        for (var inquiry : inquiries) {
            items.add(item("SUPPORT_INQUIRY", inquiry.getId(), inquiry.getCategory().name(), inquiry.getTitle(),
                    inquiry.getTitle(), inquiry.getCreatedAt(), now));
        }
        items.sort(Comparator.comparing(Item::receivedAt, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Item::type).thenComparing(Item::targetId));
        int from = (int) Math.min(page.getOffset(), items.size());
        int to = Math.min(from + page.getPageSize(), items.size());
        var content = items.subList(from, to);
        var counts = new WorkQueueResponse.Counts(applications, changes, reportRows.size(), (long) settlements.size(), payments.size(),
                refundWorks.size(), projectWarnings, (long) inquiries.size(), refundRows.size());
        return new WorkQueueResponse(List.copyOf(content), PageInfo.from(new PageImpl<>(content, page, items.size())), now, counts,
                List.of());
    }

    /** F3: 같은 사유로 작가에게 알린 뒤 48시간 재확인 전(PENDING)이면 다시 주의로 띄우지 않는다. */
    private static boolean snoozed(String reason, Project project, List<ArtistOperationNotice> notices, LocalDateTime now) {
        var type = SNOOZE_BY_REASON.get(reason);
        if (type == null) return false;
        return notices.stream().anyMatch(notice -> notice.getType() == type
                && "PENDING".equals(ArtistOperationNotices.followUpStatus(notice, project, now)));
    }

    private static String label(String reason) {
        if (reason == null) return "공동제작 주의";
        return switch (reason) {
            case "SHIPPING_DELAY" -> "발송 지연";
            case "PAYMENT_INCOMPLETE_RISK" -> "결제 미달 위험";
            case "GOAL_NOT_REACHED" -> "목표 미달";
            case "PAYMENT_INCOMPLETE" -> "결제 미달 실패";
            default -> "공동제작 주의";
        };
    }

    private static Item item(String type, Long id, String subType, String title, String targetName, LocalDateTime receivedAt,
                             LocalDateTime now) {
        long age = receivedAt == null ? 0 : Math.max(0, Duration.between(receivedAt, now).getSeconds());
        return new Item(type, id, subType, title, targetName, receivedAt, age);
    }
}
