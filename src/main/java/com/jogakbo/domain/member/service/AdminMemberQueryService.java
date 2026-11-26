package com.jogakbo.domain.member.service;

import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.file.service.ProfileFileService;
import com.jogakbo.domain.member.dto.response.AdminMemberResponses;
import com.jogakbo.domain.member.dto.response.AdminMemberResponses.*;
import com.jogakbo.domain.member.entity.*;
import com.jogakbo.domain.member.exception.MemberErrorCode;
import com.jogakbo.domain.member.repository.AdminMemberMemoRepository;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.member.repository.MemberSanctionRepository;
import com.jogakbo.domain.participation.entity.ParticipationCard;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.entity.ParticipationWallet;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.report.entity.Report;
import com.jogakbo.domain.report.entity.ReportAction;
import com.jogakbo.domain.report.entity.ReportResolution;
import com.jogakbo.global.common.PageInfo;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 관리자 회원 목록·상세. 관리자 계정은 조회 대상이 아니며 내부 메모·제재 사유는 관리자 API에서만 노출한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminMemberQueryService {
    static final Set<ProjectStatus> ONGOING = EnumSet.of(ProjectStatus.RECRUITING, ProjectStatus.PAYMENT, ProjectStatus.PRODUCTION);
    private static final Set<ProjectStatus> FINISHED = EnumSet.of(ProjectStatus.SHIPPED, ProjectStatus.FAILED, ProjectStatus.TAKEN_DOWN);
    private static final String IS_ARTIST = "(m.memberType = com.jogakbo.domain.member.entity.MemberType.ARTIST "
            + "or exists (select a.id from Artist a where a.member = m))";
    private static final String SANCTIONED = "(m.status = com.jogakbo.domain.member.entity.MemberStatus.SUSPENDED "
            + "or m.artistStatus = com.jogakbo.domain.member.entity.ArtistStatus.REVOKED)";

    private final MemberAccess access;
    private final MemberRepository members;
    private final MemberSanctionRepository sanctions;
    private final AdminMemberMemoRepository memos;
    private final ProfileFileService files;
    private final EntityManager em;

    public Search search(Long adminId, String keyword, String memberType, boolean sanctionedOnly, Pageable page) {
        access.findAdmin(adminId);
        if (memberType != null && !Set.of("FAN", "ARTIST").contains(memberType)) {
            throw new InvalidInputException("memberType: FAN 또는 ARTIST만 사용할 수 있습니다.");
        }
        String pattern = pattern(keyword);
        StringBuilder where = new StringBuilder(" where m.role = com.jogakbo.domain.member.entity.MemberRole.USER");
        if (pattern != null) {
            where.append(" and (lower(m.nickname) like :kw escape '!' or lower(m.email) like :kw escape '!'"
                    + " or exists (select a2.id from Artist a2 where a2.member = m and lower(a2.artistName) like :kw escape '!'))");
        }
        if ("ARTIST".equals(memberType)) where.append(" and ").append(IS_ARTIST);
        if ("FAN".equals(memberType)) where.append(" and not ").append(IS_ARTIST);
        if (sanctionedOnly) where.append(" and ").append(SANCTIONED);
        TypedQuery<Member> rows = em.createQuery("select m from Member m" + where + " order by m.createdAt desc, m.id desc", Member.class);
        TypedQuery<Long> total = em.createQuery("select count(m) from Member m" + where, Long.class);
        if (pattern != null) {
            rows.setParameter("kw", pattern);
            total.setParameter("kw", pattern);
        }
        List<Member> content = rows.setFirstResult((int) page.getOffset()).setMaxResults(page.getPageSize()).getResultList();
        long totalElements = total.getSingleResult();
        var items = items(content);
        return new Search(items, PageInfo.from(new PageImpl<>(items, page, totalElements)), counts());
    }

    public Detail detail(Long adminId, Long memberId) {
        access.findAdmin(adminId);
        Member member = members.findById(memberId)
                .filter(found -> found.getRole() == MemberRole.USER)
                .orElseThrow(() -> new CustomException(MemberErrorCode.MEMBER_NOT_FOUND));
        Artist artist = artists(List.of(memberId)).get(memberId);
        boolean isArtist = artist != null || member.getMemberType() == MemberType.ARTIST;
        Map<ProjectStatus, Long> projectCounts = artist == null ? Map.of() : projectStatusCounts(artist.getId());
        long participations = count("select count(p) from Participation p where p.memberId = :id and p.status <> :cancelled",
                Map.of("id", memberId, "cancelled", ParticipationStatus.CANCELLED));
        long activeParticipations = count("select count(p) from Participation p where p.memberId = :id and p.status in :active",
                Map.of("id", memberId, "active", ParticipationStatus.ACTIVE));
        long proposals = count("select count(g) from GoodsProposal g where g.member.id = :id", Map.of("id", memberId));
        String failed = " from ParticipationPayment pay, Participation p where pay.participationId = p.id and p.memberId = :id "
                + "and (pay.status = :failed or pay.lastFailedAt is not null)";
        long failures = count("select count(pay)" + failed, Map.of("id", memberId, "failed", ParticipationPayment.Status.FAILED));
        PaymentFailure latestFailure = em.createQuery("select pay, p.project.id, p.project.title" + failed
                        + " order by coalesce(pay.lastFailedAt, pay.updatedAt) desc, pay.id desc", Object[].class)
                .setParameter("id", memberId).setParameter("failed", ParticipationPayment.Status.FAILED)
                .setMaxResults(1).getResultStream().findFirst().map(row -> {
                    var payment = (ParticipationPayment) row[0];
                    String reason = payment.getLastFailureMessage() != null ? payment.getLastFailureMessage() : payment.getLastFailureCode();
                    return new PaymentFailure(payment.getId(), (Long) row[1], (String) row[2], reason,
                            payment.getLastFailedAt() != null ? payment.getLastFailedAt() : payment.getUpdatedAt());
                }).orElse(null);
        Summary summary = new Summary(
                artist == null ? null : sum(projectCounts, ONGOING),
                artist == null ? null : sum(projectCounts, FINISHED),
                participations, activeParticipations, proposals, failures);
        ArtistInfo artistInfo = artist == null ? null : new ArtistInfo(artist.getWarningCount(), artist.isVerified(),
                artist.getChannels(),
                new Performance(projectCounts.getOrDefault(ProjectStatus.SHIPPED, 0L),
                        projectCounts.getOrDefault(ProjectStatus.FAILED, 0L),
                        projectCounts.getOrDefault(ProjectStatus.TAKEN_DOWN, 0L), null, null),
                activeProjects(artist.getId()));
        return new Detail(member.getId(), member.getSanctionVersion(), member.getNickname(), member.getEmail(),
                isArtist ? "ARTIST" : "FAN", member.getMemberType().name(), member.getStatus().name(), member.getCountryCode(),
                image(member), artist == null ? null : artist.getId(),
                member.getArtistStatus() == null ? null : member.getArtistStatus().name(),
                summary, latestFailure, artistInfo, paymentMethods(memberId), sanctionHistory(member, artist),
                memoList(memberId), member.getSuspendedUntil(), member.getCreatedAt(), null);
    }

    private List<Item> items(List<Member> content) {
        if (content.isEmpty()) return List.of();
        var ids = content.stream().map(Member::getId).toList();
        var artistByMember = artists(ids);
        var artistIds = artistByMember.values().stream().map(Artist::getId).toList();
        Map<Long, Long> active = artistIds.isEmpty() ? Map.of() : grouped("""
                select p.artist.id, count(p) from Project p where p.artist.id in :ids and p.status in :statuses group by p.artist.id
                """, Map.of("ids", artistIds, "statuses", ONGOING));
        Map<Long, Long> tickets = grouped("""
                select p.memberId, count(p) from Participation p where p.memberId in :ids and p.status <> :cancelled group by p.memberId
                """, Map.of("ids", ids, "cancelled", ParticipationStatus.CANCELLED));
        return content.stream().map(member -> {
            Artist artist = artistByMember.get(member.getId());
            boolean isArtist = artist != null || member.getMemberType() == MemberType.ARTIST;
            return new Item(member.getId(), member.getNickname(), artist == null ? null : artist.getArtistName(),
                    isArtist ? "ARTIST" : "FAN", member.getMemberType().name(), member.getStatus().name(), member.getCountryCode(),
                    artist != null && artist.isVerified(), artist == null ? 0 : artist.getWarningCount(),
                    artist == null ? null : active.getOrDefault(artist.getId(), 0L),
                    tickets.getOrDefault(member.getId(), 0L), image(member), member.getSuspendedUntil(), member.getArtistStatus()==null?null:member.getArtistStatus().name());
        }).toList();
    }

    private Counts counts() {
        String base = "select count(m) from Member m where m.role = com.jogakbo.domain.member.entity.MemberRole.USER";
        return new Counts(
                count(base, Map.of()),
                count(base + " and not " + IS_ARTIST, Map.of()),
                count(base + " and " + IS_ARTIST, Map.of()),
                count(base + " and " + SANCTIONED, Map.of()),
                count(base + " and m.status = com.jogakbo.domain.member.entity.MemberStatus.WITHDRAWN", Map.of()));
    }

    private Map<Long, Artist> artists(Collection<Long> memberIds) {
        return em.createQuery("select a from Artist a where a.member.id in :ids", Artist.class)
                .setParameter("ids", memberIds).getResultStream()
                .collect(Collectors.toMap(a -> a.getMember().getId(), Function.identity(), (first, ignored) -> first));
    }

    private Map<ProjectStatus, Long> projectStatusCounts(Long artistId) {
        return em.createQuery("select p.status, count(p) from Project p where p.artist.id = :id group by p.status", Object[].class)
                .setParameter("id", artistId).getResultStream()
                .collect(Collectors.toMap(row -> (ProjectStatus) row[0], row -> (Long) row[1]));
    }

    private List<ActiveProject> activeProjects(Long artistId) {
        LocalDate today = LocalDate.now();
        return em.createQuery("select p from Project p where p.artist.id = :id and p.status in :statuses order by p.createdAt desc, p.id desc",
                        Project.class).setParameter("id", artistId).setParameter("statuses", ONGOING).getResultStream()
                .map(project -> new ActiveProject(project.getId(), project.getTitle(), project.getStatus().name(),
                        project.getExpectedShippingDate(), project.getStatus() == ProjectStatus.PRODUCTION
                        && project.getExpectedShippingDate() != null && project.getExpectedShippingDate().isBefore(today)))
                .toList();
    }

    private PaymentMethods paymentMethods(Long memberId) {
        var cards = em.createQuery("select c from ParticipationCard c where c.memberId = :id and c.deletedAt is null order by c.id",
                        ParticipationCard.class).setParameter("id", memberId).getResultStream()
                .map(card -> new Card(card.getBrand(), card.getLast4(), card.isDefaultCard())).toList();
        var wallet = em.createQuery("select w from ParticipationWallet w where w.memberId = :id", ParticipationWallet.class)
                .setParameter("id", memberId).getResultStream().findFirst()
                .map(found -> new Wallet(mask(found.getAddress()),
                        found.getBalanceUsdc().setScale(6, RoundingMode.DOWN).toPlainString(), found.getNetwork()))
                .orElse(null);
        return new PaymentMethods(cards, wallet);
    }

    private List<Sanction> sanctionHistory(Member member, Artist artist) {
        List<Sanction> history = new ArrayList<>();
        for (MemberSanction sanction : sanctions.findByMemberIdOrderByCreatedAtDescIdDesc(member.getId())) {
            history.add(new Sanction(sanction.getType().name(), sanction.getReason(), "PROCESSED",
                    sanction.getActorId() == null ? "SYSTEM" : "ADMIN",
                    sanction.getDuration() == null ? null : sanction.getDuration().name(),
                    sanction.getSuspendedUntil(), sanction.getCreatedAt(), sanction.getActorId(), actorName(sanction.getActorId())));
        }
        if (artist != null) {
            em.createQuery("select r from ReportResolution r where r.artistId = :id and r.action in :actions", ReportResolution.class)
                    .setParameter("id", artist.getId())
                    .setParameter("actions", EnumSet.of(ReportAction.WARN_ARTIST, ReportAction.REVOKE_VERIFICATION, ReportAction.TAKE_DOWN_PROJECT))
                    .getResultStream().forEach(resolution -> history.add(new Sanction(switch (resolution.getAction()) {
                        case WARN_ARTIST -> "WARNING";
                        case REVOKE_VERIFICATION -> "VERIFICATION_REVOKED";
                        default -> "PROJECT_TAKEN_DOWN";
                    }, resolution.getReason(), "PROCESSED", "ADMIN", null, null, resolution.getCreatedAt(), resolution.getActorId(), actorName(resolution.getActorId()))));
            em.createQuery("""
                            select o.reason, o.occurredAt, o.actorId, o.actorName from OperationAuditLog o
                            where o.category = 'PROJECT' and o.actionType = 'TAKE_DOWN_PROJECT' and o.targetType = 'PROJECT'
                              and o.targetId in (select p.id from Project p where p.artist.id = :id)
                            """, Object[].class).setParameter("id", artist.getId()).getResultStream()
                    .forEach(row -> history.add(new Sanction("PROJECT_TAKEN_DOWN", (String) row[0], "PROCESSED", "ADMIN", null, null,
                            (java.time.LocalDateTime) row[1], (Long)row[2], (String)row[3])));
            em.createQuery("select r from Report r where r.target.artistId = :id and r.status = :received", Report.class)
                    .setParameter("id", artist.getId()).setParameter("received", Report.Status.RECEIVED).getResultStream()
                    .forEach(report -> history.add(new Sanction("REPORT_RECEIVED", report.getReason(), "IN_REVIEW", null, null, null,
                            report.getCreatedAt(), null, null)));
        }
        history.sort(Comparator.comparing(Sanction::occurredAt, Comparator.nullsLast(Comparator.reverseOrder())));
        return history;
    }

    private String actorName(Long id) { return id==null?null:members.findById(id).map(Member::getNickname).orElse(null); }

    private List<AdminMemberResponses.Memo> memoList(Long memberId) {
        var rows = memos.findByMemberIdOrderByCreatedAtDescIdDesc(memberId);
        var authorIds = rows.stream().map(AdminMemberMemo::getAuthorId).distinct().toList();
        Map<Long, String> names = authorIds.isEmpty() ? Map.of() : members.findAllById(authorIds).stream()
                .collect(Collectors.toMap(Member::getId, Member::getNickname));
        return rows.stream().map(memo -> new AdminMemberResponses.Memo(memo.getId(), memo.getContent(), memo.getAuthorId(),
                names.get(memo.getAuthorId()), memo.getCreatedAt())).toList();
    }

    private String image(Member member) {
        return member.getProfileImageKey() == null ? null : files.findImageUrl(member.getProfileImageKey()).orElse(null);
    }

    private long count(String jpql, Map<String, Object> parameters) {
        var query = em.createQuery(jpql, Long.class);
        parameters.forEach(query::setParameter);
        return query.getSingleResult();
    }

    private Map<Long, Long> grouped(String jpql, Map<String, Object> parameters) {
        var query = em.createQuery(jpql, Object[].class);
        parameters.forEach(query::setParameter);
        return query.getResultStream().collect(Collectors.toMap(row -> (Long) row[0], row -> (Long) row[1]));
    }

    private static long sum(Map<ProjectStatus, Long> counts, Set<ProjectStatus> statuses) {
        return statuses.stream().mapToLong(status -> counts.getOrDefault(status, 0L)).sum();
    }

    static String pattern(String keyword) {
        if (keyword == null || keyword.isBlank()) return null;
        String text = keyword.strip();
        if (text.length() > 100) throw new InvalidInputException("keyword: 100자 이하로 입력해 주세요.");
        return "%" + text.toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }

    private static String mask(String address) {
        if (address == null || address.length() <= 10) return address;
        return address.substring(0, 6) + "…" + address.substring(address.length() - 4);
    }
}
