package com.jogakbo.domain.project.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.service.NotificationPublisher;
import com.jogakbo.domain.project.dto.request.ProjectInquiryRequests;
import com.jogakbo.domain.project.dto.response.ProjectInquiryResponses;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectInquiry;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.global.common.IdempotencyKeys;
import com.jogakbo.global.common.PageInfo;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ProjectInquiryService {
    private final MemberAccess access;
    private final ArtistRepository artists;
    private final NotificationPublisher notifications;
    private final ObjectMapper json;
    private final EntityManager em;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProjectInquiryResponses.Created create(Long memberId, Long projectId, String key,
                                                   ProjectInquiryRequests.Create request) {
        Member writer = access.lockUser(memberId);
        String hash = IdempotencyKeys.hashKey(key);
        String fingerprint = IdempotencyKeys.fingerprint(json, projectId, request.content(), request.secret());
        if (hash != null) {
            var previous = em.createQuery(
                    "select i from ProjectInquiry i where i.writer.id=:writer and i.keyHash=:key", ProjectInquiry.class)
                    .setParameter("writer", memberId).setParameter("key", hash).getResultStream().findFirst();
            if (previous.isPresent()) {
                if (!fingerprint.equals(previous.get().getFingerprint())) throw conflict();
                return created(previous.get(), em.find(Project.class, previous.get().getProjectId()).getTitle());
            }
        }
        Project project = visibleProject(projectId);
        ProjectInquiry inquiry = new ProjectInquiry(projectId, writer, request.content(), request.secret(), hash, fingerprint);
        em.persist(inquiry);
        em.flush();
        Long artistMemberId = project.getArtist().getMember().getId();
        notifications.publish(artistMemberId,
                new NotificationPublisher.Notice(Notification.Type.PROJECT_INQUIRY,
                        Notification.TargetType.PROJECT_INQUIRY, inquiry.getId(),
                        NotificationPublisher.PushPreference.GENERAL, null),
                language -> new NotificationPublisher.Text(
                        label(language, "새 작가 문의가 도착했어요", "New project inquiry", "新しいお問い合わせ", "May bagong tanong"),
                        preview(request.content())));
        return created(inquiry, project.getTitle());
    }

    @Transactional(readOnly = true)
    public ProjectInquiryResponses.Page listMine(Long memberId, String status, int page, int size) {
        access.findUser(memberId);
        ProjectInquiry.Status state = parseStatus(status);
        String filter = state == null ? "" : " and i.status=:status";
        String where = " from ProjectInquiry i where i.writer.id=:writer" + filter;
        var count = em.createQuery("select count(i)" + where, Long.class).setParameter("writer", memberId);
        var query = em.createQuery("select i" + where + " order by i.createdAt desc,i.id desc", ProjectInquiry.class)
                .setParameter("writer", memberId);
        if (state != null) { count.setParameter("status", state); query.setParameter("status", state); }
        long total = count.getSingleResult();
        var rows = query.setFirstResult(Math.toIntExact((long) page * size)).setMaxResults(size).getResultStream()
                .map(i -> {
                    Project p = em.find(Project.class, i.getProjectId());
                    return new ProjectInquiryResponses.Item(i.getId(), p.getTitle(), ProjectInquiryResponses.CATEGORY,
                            i.getStatus(), i.getCreatedAt(),
                            i.getAnsweredAt(), new ProjectInquiryResponses.Project(p.getId(), p.getTitle()));
                }).toList();
        return new ProjectInquiryResponses.Page(rows, pageInfo(page, size, total), counts(memberId, null));
    }

    @Transactional(readOnly = true)
    public ProjectInquiryResponses.Detail detailMine(Long memberId, Long id) {
        access.findUser(memberId);
        ProjectInquiry i = find(id);
        if (!i.getWriter().getId().equals(memberId)) throw missing();
        Project p = em.find(Project.class, i.getProjectId());
        return new ProjectInquiryResponses.Detail(i.getId(), ProjectInquiryResponses.CATEGORY, p.getTitle(),
                i.getContent(), i.isSecret(),
                i.getStatus(), i.getCreatedAt(), answer(i, p),
                new ProjectInquiryResponses.ProjectDetail(p.getId(), p.getTitle(), p.getStatus()));
    }

    @Transactional(readOnly = true)
    public ProjectInquiryResponses.ArtistPage listArtist(Long memberId, String status, Long projectId,
                                                          int page, int size) {
        Artist artist = artist(memberId);
        ProjectInquiry.Status state = parseStatus(status);
        if (projectId != null && projectId <= 0) throw new InvalidInputException("projectId: 양의 정수를 입력해 주세요.");
        String where = " from ProjectInquiry i, Project p where p.id=i.projectId and p.artist.id=:artist"
                + (state == null ? "" : " and i.status=:status")
                + (projectId == null ? "" : " and p.id=:project");
        var count = em.createQuery("select count(i)" + where, Long.class).setParameter("artist", artist.getId());
        var query = em.createQuery("select i" + where +
                (state == ProjectInquiry.Status.WAITING ? " order by i.createdAt,i.id" : " order by i.createdAt desc,i.id desc"),
                ProjectInquiry.class).setParameter("artist", artist.getId());
        if (state != null) { count.setParameter("status", state); query.setParameter("status", state); }
        if (projectId != null) { count.setParameter("project", projectId); query.setParameter("project", projectId); }
        long total = count.getSingleResult();
        var rows = query.setFirstResult(Math.toIntExact((long) page * size)).setMaxResults(size).getResultStream()
                .map(i -> {
                    Project p = em.find(Project.class, i.getProjectId());
                    return new ProjectInquiryResponses.ArtistItem(i.getId(), p.getTitle(),
                            ProjectInquiryResponses.CATEGORY, i.getStatus(),
                            i.getCreatedAt(), i.getAnsweredAt(), i.getWriter().getNickname(), i.getWriter().getMemberType().name(), i.getWriter().getId(),
                            p.getTitle(), p.getId(), i.isSecret(), questionPreview(i.getContent()));
                }).toList();
        return new ProjectInquiryResponses.ArtistPage(rows, pageInfo(page, size, total),
                counts(null, artist.getId()));
    }

    @Transactional(readOnly = true)
    public ProjectInquiryResponses.ArtistDetail detailArtist(Long memberId, Long id) {
        Artist artist = artist(memberId);
        ProjectInquiry i = find(id);
        Project p = em.find(Project.class, i.getProjectId());
        if (p == null || !p.getArtist().getId().equals(artist.getId())) throw missing();
        return artistDetail(i, p);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProjectInquiryResponses.Answered answer(Long memberId, Long id, ProjectInquiryRequests.Answer request) {
        Artist artist = artist(memberId);
        ProjectInquiry i = em.find(ProjectInquiry.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (i == null) throw missing();
        Project p = em.find(Project.class, i.getProjectId());
        if (p == null || !p.getArtist().getId().equals(artist.getId())) throw missing();
        if (i.getStatus() != ProjectInquiry.Status.WAITING || i.getVersion() != request.expectedVersion()) throw conflict();
        i.answer(request.content(), memberId);
        notifications.publish(i.getWriter().getId(),
                new NotificationPublisher.Notice(Notification.Type.PROJECT_INQUIRY_ANSWER,
                        Notification.TargetType.PROJECT_INQUIRY, i.getId(),
                        NotificationPublisher.PushPreference.GENERAL, null),
                language -> new NotificationPublisher.Text(
                        label(language, "작가 답변이 도착했어요", "The artist answered your inquiry",
                                "作家から回答が届きました", "Sumagot ang artist"), preview(request.content())));
        return new ProjectInquiryResponses.Answered(i.getId(), i.getStatus(), i.getAnsweredAt(),
                new ProjectInquiryResponses.Delivery("STORED"), i.getVersion());
    }

    private Artist artist(Long memberId) {
        access.findArtist(memberId);
        return artists.findByMemberId(memberId).orElseThrow(ProjectInquiryService::missing);
    }

    private Project visibleProject(Long id) {
        Project project = em.find(Project.class, id);
        if (project == null || !ProjectStatus.VISIBLE_CONTENT.contains(project.getStatus()))
            throw new CustomException(ProjectErrorCode.PROJECT_NOT_FOUND);
        return project;
    }

    private ProjectInquiry find(Long id) {
        ProjectInquiry inquiry = em.find(ProjectInquiry.class, id);
        if (inquiry == null) throw missing();
        return inquiry;
    }

    private Map<String, Long> counts(Long memberId, Long artistId) {
        Map<String, Long> values = new LinkedHashMap<>();
        long all = 0;
        for (ProjectInquiry.Status status : ProjectInquiry.Status.values()) {
            String from = artistId == null
                    ? " from ProjectInquiry i where i.writer.id=:owner and i.status=:status"
                    : " from ProjectInquiry i, Project p where p.id=i.projectId and p.artist.id=:owner and i.status=:status";
            long n = em.createQuery("select count(i)" + from, Long.class)
                    .setParameter("owner", artistId == null ? memberId : artistId)
                    .setParameter("status", status).getSingleResult();
            values.put(status.name(), n);
            all += n;
        }
        values.put("ALL", all);
        return values;
    }

    private static ProjectInquiry.Status parseStatus(String status) {
        if ("WAITING".equals(status)) return ProjectInquiry.Status.WAITING;
        if ("ANSWERED".equals(status)) return ProjectInquiry.Status.ANSWERED;
        if ("ALL".equals(status)) return null;
        throw new InvalidInputException("status: 허용된 문의 상태를 선택해 주세요.");
    }

    private static ProjectInquiryResponses.ArtistDetail artistDetail(ProjectInquiry i, Project p) {
        return new ProjectInquiryResponses.ArtistDetail(i.getId(), ProjectInquiryResponses.CATEGORY, p.getTitle(),
                i.getContent(), i.isSecret(),
                i.getStatus(), i.getCreatedAt(), answer(i, p), i.getVersion(),
                new ProjectInquiryResponses.Member(i.getWriter().getId(), i.getWriter().getNickname(), i.getWriter().getMemberType().name()),
                p.getId(), p.getTitle());
    }

    private static ProjectInquiryResponses.Answer answer(ProjectInquiry i, Project p) {
        return i.getAnsweredAt() == null ? null :
                new ProjectInquiryResponses.Answer(i.getAnswerContent(), p.getArtist().getArtistName(), i.getAnsweredAt());
    }

    private static ProjectInquiryResponses.Created created(ProjectInquiry i, String projectTitle) {
        return new ProjectInquiryResponses.Created(i.getId(), ProjectInquiryResponses.CATEGORY, projectTitle,
                i.getProjectId(), i.getStatus(), i.getCreatedAt());
    }

    private static PageInfo pageInfo(int page, int size, long total) {
        return new PageInfo(page, size, total, Math.toIntExact(Math.ceilDiv(total, size)));
    }

    private static String preview(String text) { return text.substring(0, Math.min(500, text.length())); }
    private static String questionPreview(String text) {
        String normalized = text.replaceAll("\\s+", " ").strip();
        return normalized.substring(0, normalized.offsetByCodePoints(0, Math.min(160, normalized.codePointCount(0, normalized.length()))));
    }
    private static String label(String language, String ko, String en, String ja, String fil) {
        return switch (language) { case "en" -> en; case "ja" -> ja; case "fil" -> fil; default -> ko; };
    }
    private static CustomException missing() { return new CustomException(ProjectErrorCode.INQUIRY_NOT_FOUND); }
    private static CustomException conflict() { return new CustomException(ProjectErrorCode.INQUIRY_CONFLICT); }
}
