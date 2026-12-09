package com.jogakbo.domain.artist.service;

import com.jogakbo.domain.artist.dto.request.ArtistApplicationDecision;
import com.jogakbo.domain.artist.dto.request.ArtistChangeDecision;
import com.jogakbo.domain.artist.dto.response.AdminArtistChangeResponse;
import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.entity.ArtistRequest;
import com.jogakbo.domain.artist.exception.ArtistApplicationErrorCode;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.artist.repository.ArtistRequestRepository;
import com.jogakbo.domain.auth.service.SignupNames;
import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.service.NotificationPublisher;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.global.common.PageInfo;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class AdminArtistChangeService {
    private static final Set<ArtistRequest.Type> CHANGE_TYPES = Set.of(ArtistRequest.Type.NAME_CHANGE, ArtistRequest.Type.SNS_CHANGE);
    private static final Set<ProjectStatus> ACTIVE_PROJECTS =
            Set.of(ProjectStatus.RECRUITING, ProjectStatus.PAYMENT, ProjectStatus.PRODUCTION);

    private final com.jogakbo.domain.common.repository.OperationAuditLogRepository auditLogs;
    private final MemberAccess access;
    private final MemberRepository members;
    private final ArtistRepository artists;
    private final ArtistRequestRepository requests;
    private final ProjectRepository projects;
    private final ArtistNames names;
    private final ArtistNameChanges nameChanges;
    private final NotificationPublisher notifications;

    @Transactional(readOnly = true)
    public AdminArtistChangeResponse.Search list(Long adminId, String keyword, ArtistRequest.Status status, Pageable page) {
        access.findAdmin(adminId);
        String term = keyword.strip().toLowerCase(Locale.ROOT);
        var result = requests.searchChanges(status, term, page);
        var items = result.map(row -> {
            var request = row.getRequest();
            return new AdminArtistChangeResponse.Item(request.getId(), row.getArtistId(), request.getType(),
                    request.getStatus(), request.getBeforeValue(), request.afterValue(), request.getCreatedAt(),
                    artists.findById(row.getArtistId()).orElseThrow(AdminArtistChangeService::notFound).getArtistName(), request.getReviewedAt(), rejection(request));
        });
        var counts = new EnumMap<ArtistRequest.Status, Long>(ArtistRequest.Status.class);
        for (ArtistRequest.Status state : ArtistRequest.Status.values()) counts.put(state, 0L);
        requests.countChanges(term).forEach(row -> counts.put(row.getStatus(), row.getTotal()));
        return new AdminArtistChangeResponse.Search(items.getContent(), PageInfo.from(items), counts);
    }

    @Transactional(readOnly = true)
    public AdminArtistChangeResponse.Detail detail(Long adminId, Long requestId) {
        access.findAdmin(adminId);
        ArtistRequest request = findChange(requestId);
        Artist artist = artists.findByMemberId(request.getMemberId()).orElseThrow(AdminArtistChangeService::notFound);
        boolean nameChange = request.getType() == ArtistRequest.Type.NAME_CHANGE;
        var before = snapshot(request, true);
        var after = snapshot(request, false);
        LocalDateTime lastApproved = nameChange ? nameChanges.lastApproved(request.getMemberId()).orElse(null) : null;
        return new AdminArtistChangeResponse.Detail(requestId, request.getType(), request.getStatus(),
                request.getVersion(), artist.getId(), before, after, request.getChangeReason(),
                nameChange && request.getArtistName() != null && names.isTaken(request.getArtistName(), request.getMemberId()),
                projects.countByArtistIdAndStatusIn(artist.getId(), ACTIVE_PROJECTS),
                lastApproved, lastApproved == null ? null : lastApproved.plusDays(30), request.getVerificationCode(),
                new AdminArtistChangeResponse.SnsReview(request.isVerificationChecked(),
                        request.isVerificationChecked() ? request.getReviewedAt() : null, null), artist.getProfileImageUrl(), artist.getArtistName(), request.getReviewedAt(), rejection(request));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AdminArtistChangeResponse.Reviewed decide(Long adminId, Long requestId, ArtistChangeDecision input) {
        var admin = access.findAdmin(adminId);
        var target = requests.findChangeTarget(requestId, CHANGE_TYPES).orElseThrow(AdminArtistChangeService::notFound);
        Long memberId = target.getMemberId();
        Member member = members.findLockedById(memberId).orElseThrow(AdminArtistChangeService::notFound);
        Artist artist = artists.findLockedByMemberId(memberId).orElseThrow(AdminArtistChangeService::notFound);
        ArtistRequest request = requests.findLockedByIdAndType(requestId, target.getType())
                .orElseThrow(AdminArtistChangeService::notFound);
        if (member.getRole() != MemberRole.USER || member.getStatus() != MemberStatus.ACTIVE
                || member.getArtistStatus() != ArtistStatus.APPROVED || request.getStatus() != ArtistRequest.Status.PENDING
                || request.getVersion() != input.expectedVersion()) {
            throw conflict();
        }

        LocalDateTime now = LocalDateTime.now();
        boolean approved = input.decision() == ArtistApplicationDecision.Decision.APPROVED;
        boolean nameChange = request.getType() == ArtistRequest.Type.NAME_CHANGE;
        boolean snsChecked = !nameChange && Boolean.TRUE.equals(input.snsVerificationChecked());
        String reason = approved ? null : rejection(input.rejection());
        long affectedProjects = 0;
        if (approved) {
            if (input.rejection() != null) {
                throw new InvalidInputException("rejection: 승인할 때는 반려 사유를 보낼 수 없습니다.");
            }
            if (nameChange) {
                approveName(artist, member, request, now);
                affectedProjects = projects.countByArtistIdAndStatusIn(artist.getId(), ProjectStatus.VISIBLE_CONTENT);
            } else {
                approveSns(artist, request, snsChecked);
            }
            names.saveProfile(artist);
        }
        ArtistRequest.Status state = approved ? ArtistRequest.Status.APPROVED : ArtistRequest.Status.REJECTED;
        request.review(state, adminId, now, snsChecked, approved ? null : "정보 변경 요청이 반려됐어요", reason);
        notifications.publish(memberId, new NotificationPublisher.Notice(Notification.Type.ARTIST_CHANGE_RESULT,
                Notification.TargetType.ARTIST, artist.getId(), NotificationPublisher.PushPreference.GENERAL, null),
                language -> resultText(language, approved, reason));
        auditLogs.save(com.jogakbo.domain.common.entity.OperationAuditLog.operation(
                "CHANGE_REQUEST", approved ? "APPROVED" : "REJECTED", "ARTIST_CHANGE_REQUEST", requestId,
                artist.getArtistName(), adminId, admin.getNickname(),
                approved ? "승인" : "반려", reason,
                java.util.Map.of("status", "PENDING"), java.util.Map.of("status", state.name()), null, null));
        return new AdminArtistChangeResponse.Reviewed(requestId, state, artist.getId(), now, affectedProjects);
    }

    private void approveName(Artist artist, Member member, ArtistRequest request, LocalDateTime now) {
        if (!Objects.equals(artist.getArtistName(), request.getBeforeValue())
                || !Objects.equals(artist.getRomanizedName(), request.getBeforeRomanizedName())
                || !nameChanges.canChange(member.getId(), now)) {
            throw conflict();
        }
        String name = SignupNames.normalize(request.getArtistName(), MemberType.ARTIST);
        names.lockAndRequireAvailable(name, member.getId());
        artist.changeDisplayName(name, request.getRomanizedName());
        if (member.getMemberType() == MemberType.ARTIST) {
            member.updateNickname(name);
        }
    }

    private static void approveSns(Artist artist, ArtistRequest request, boolean checked) {
        if (!Objects.equals(artist.getSnsUrl(), request.getBeforeValue())) {
            throw conflict();
        }
        if (!checked || request.getVerificationCode() == null || request.getVerificationCode().isBlank()) {
            throw new InvalidInputException("snsVerificationChecked: 새 SNS 계정의 인증 코드 확인이 필요합니다.");
        }
        String url = ArtistApplicationService.optionalUrl("snsUrl", request.getSnsUrl());
        if (url == null) throw new InvalidInputException("snsUrl: 새 SNS 주소가 필요합니다.");
        artist.changeSnsUrl(url);
    }

    private ArtistRequest findChange(Long id) {
        return requests.findByIdAndTypeIn(id, CHANGE_TYPES).orElseThrow(AdminArtistChangeService::notFound);
    }

    private static com.jogakbo.domain.artist.dto.response.ArtistApplicationResponse.Rejection rejection(ArtistRequest request) {
        return request.getRejectionTitle()==null?null:new com.jogakbo.domain.artist.dto.response.ArtistApplicationResponse.Rejection(request.getRejectionTitle(),request.getRejectionDescription());
    }

    private static AdminArtistChangeResponse.Snapshot snapshot(ArtistRequest request, boolean before) {
        if (request.getType() == ArtistRequest.Type.SNS_CHANGE) {
            return new AdminArtistChangeResponse.Snapshot(null, null, before ? request.getBeforeValue() : request.getSnsUrl());
        }
        return new AdminArtistChangeResponse.Snapshot(before ? request.getBeforeValue() : request.getArtistName(),
                before ? request.getBeforeRomanizedName() : request.getRomanizedName(), null);
    }

    private static String rejection(ArtistChangeDecision.Rejection input) {
        if (input == null || input.description() == null || input.description().isBlank()) {
            throw new InvalidInputException("rejection.description: 반려 사유를 입력해 주세요.");
        }
        return input.description().strip();
    }

    private static NotificationPublisher.Text resultText(String language, boolean approved, String reason) {
        String title = switch (language) {
            case "en" -> approved ? "Artist profile change approved" : "Artist profile change rejected";
            case "ja" -> approved ? "作家プロフィールの変更が承認されました" : "作家プロフィールの変更が承認されませんでした";
            case "fil" -> approved ? "Naaprubahan ang pagbabago sa artist profile" : "Hindi naaprubahan ang pagbabago sa artist profile";
            default -> approved ? "작가 정보 변경이 승인됐어요" : "작가 정보 변경 요청이 반려됐어요";
        };
        return new NotificationPublisher.Text(title, reason);
    }

    private static CustomException notFound() {
        return new CustomException(ArtistApplicationErrorCode.REVIEW_TARGET_NOT_FOUND);
    }

    private static CustomException conflict() {
        return new CustomException(ArtistApplicationErrorCode.REVIEW_CONFLICT);
    }
}
