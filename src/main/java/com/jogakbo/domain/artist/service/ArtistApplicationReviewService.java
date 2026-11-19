package com.jogakbo.domain.artist.service;

import com.jogakbo.domain.artist.dto.request.ArtistApplicationDecision;
import com.jogakbo.domain.artist.dto.response.AdminArtistApplicationResponse;
import com.jogakbo.domain.artist.dto.response.ArtistApplicationResponse.Rejection;
import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.entity.ArtistRequest;
import com.jogakbo.domain.artist.exception.ArtistApplicationErrorCode;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.artist.repository.ArtistRequestRepository;
import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.service.NotificationPublisher;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class ArtistApplicationReviewService {
    private final MemberAccess access;
    private final MemberRepository members;
    private final ArtistRequestRepository requests;
    private final ArtistRepository artists;
    private final ArtistNames names;
    private final NotificationPublisher notifications;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AdminArtistApplicationResponse.Reviewed decide(Long adminId, Long applicationId, ArtistApplicationDecision input) {
        access.findAdmin(adminId);
        Long memberId = requests.findTargetMemberId(applicationId, ArtistRequest.Type.APPLICATION)
                .orElseThrow(ArtistApplicationReviewService::notFound);
        Member member = members.findLockedById(memberId).orElseThrow(ArtistApplicationReviewService::notFound);
        ArtistRequest request = requests.findLockedByIdAndType(applicationId, ArtistRequest.Type.APPLICATION)
                .orElseThrow(ArtistApplicationReviewService::notFound);
        if (request.getStatus() != ArtistRequest.Status.PENDING || request.getVersion() != input.expectedVersion()
                || member.getStatus() != MemberStatus.ACTIVE || member.getRole() != MemberRole.USER
                || member.getArtistStatus() == ArtistStatus.APPROVED) {
            throw new CustomException(ArtistApplicationErrorCode.REVIEW_CONFLICT);
        }

        LocalDateTime now = LocalDateTime.now();
        boolean approved = input.decision() == ArtistApplicationDecision.Decision.APPROVED;
        boolean snsChecked = request.getSnsUrl() != null && Boolean.TRUE.equals(input.snsVerificationChecked());
        Rejection rejection = approved ? null : rejectionOf(input.rejection());
        Long artistId = approved ? approve(member, request, input, snsChecked, now) : null;
        ArtistRequest.Status state = approved ? ArtistRequest.Status.APPROVED : ArtistRequest.Status.REJECTED;
        request.review(state, adminId, now, snsChecked, rejection == null ? null : rejection.title(),
                rejection == null ? null : rejection.description());
        member.updateArtistStatus(approved ? ArtistStatus.APPROVED : ArtistStatus.REJECTED);
        notifications.publish(memberId, new NotificationPublisher.Notice(Notification.Type.ARTIST_APPLICATION_RESULT,
                Notification.TargetType.ARTIST_APPLICATION, applicationId, NotificationPublisher.PushPreference.GENERAL,
                null), language -> resultText(language, approved));
        return new AdminArtistApplicationResponse.Reviewed(applicationId, state, artistId, now);
    }

    private Long approve(Member member, ArtistRequest request, ArtistApplicationDecision input, boolean snsChecked,
                         LocalDateTime now) {
        if (input.rejection() != null) {
            throw new InvalidInputException("rejection: 승인할 때는 반려 사유를 보낼 수 없습니다.");
        }
        if (request.getSnsUrl() == null && request.getPortfolioUrl() == null) {
            throw new InvalidInputException("approval: 대표 SNS 링크 또는 포트폴리오 사이트가 필요합니다.");
        }
        if (request.getPortfolioUrl() == null && request.getVerificationCode() != null && !snsChecked) {
            throw new InvalidInputException("snsVerificationChecked: 발급된 SNS 인증 코드의 확인이 필요합니다.");
        }
        names.requireAvailable(request.getArtistName(), member.getId());
        Artist artist = artists.findByMemberId(member.getId()).orElseGet(() -> Artist.forMember(member));
        artist.approve(request, now);
        if (member.getMemberType() == MemberType.ARTIST) {
            member.updateNickname(request.getArtistName());
        }
        try {
            return artists.saveAndFlush(artist).getId();
        } catch (DataIntegrityViolationException exception) {
            String message = exception.getMostSpecificCause().getMessage();
            if (message != null) {
                String detail = message.toLowerCase(Locale.ROOT);
                if (detail.contains("uk_artists_artist_name") || detail.contains("uk_members_type_name")) {
                    throw new CustomException(AuthErrorCode.ARTIST_NAME_ALREADY_EXISTS);
                }
            }
            throw exception;
        }
    }

    private static Rejection rejectionOf(ArtistApplicationDecision.Rejection input) {
        if (input == null) {
            throw new InvalidInputException("rejection: 반려 사유를 입력해 주세요.");
        }
        return switch (input.reasonCode()) {
            case PORTFOLIO_UNVERIFIABLE -> new Rejection("포트폴리오를 확인할 수 없어요",
                    "포트폴리오에서 본인의 작품을 확인할 수 있도록 보완해 주세요.");
            case SNS_CODE_NOT_FOUND -> new Rejection("SNS 인증 코드를 확인할 수 없어요",
                    "제출한 SNS 프로필과 안내된 인증 정보를 확인해 주세요.");
            case GOODS_MISMATCH -> new Rejection("제출한 작품을 확인해 주세요",
                    "신청한 굿즈 활동과 관련된 본인의 작품을 제출해 주세요.");
            case OTHER -> {
                if (input.description() == null || input.description().isBlank()) {
                    throw new InvalidInputException("rejection.description: 반려 사유를 입력해 주세요.");
                }
                yield new Rejection("작가 신청을 보완해 주세요", input.description().strip());
            }
        };
    }

    private static NotificationPublisher.Text resultText(String language, boolean approved) {
        return switch (language) {
            case "en" -> approved ? new NotificationPublisher.Text("Artist application approved", "Artist mode is now available.")
                    : new NotificationPublisher.Text("Artist application reviewed", "Check the result before applying again.");
            case "ja" -> approved ? new NotificationPublisher.Text("作家申請が承認されました", "作家モードをご利用いただけます。")
                    : new NotificationPublisher.Text("作家申請の審査が終わりました", "結果を確認してから再申請してください。");
            case "fil" -> approved ? new NotificationPublisher.Text("Naaprubahan ang aplikasyon bilang artist", "Maaari nang gamitin ang artist mode.")
                    : new NotificationPublisher.Text("Nasuri na ang aplikasyon bilang artist", "Tingnan ang resulta bago muling mag-apply.");
            default -> approved ? new NotificationPublisher.Text("작가 신청이 승인됐어요", "작가 모드를 사용할 수 있어요.")
                    : new NotificationPublisher.Text("작가 신청 심사가 끝났어요", "결과를 확인하고 다시 신청할 수 있어요.");
        };
    }

    private static CustomException notFound() {
        return new CustomException(ArtistApplicationErrorCode.REVIEW_TARGET_NOT_FOUND);
    }
}
