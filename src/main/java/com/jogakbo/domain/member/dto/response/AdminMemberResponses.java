package com.jogakbo.domain.member.dto.response;

import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.global.common.PageInfo;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class AdminMemberResponses {
    private AdminMemberResponses() {}

    public record Search(List<Item> content, PageInfo pageInfo, Counts counts) {}

    public record Item(
            Long memberId,
            String nickname,
            @Schema(description = "작가 활동명. 작가 프로필이 없으면 null") String artistName,
            @Schema(description = "목록 칩 기준 유형. 작가 프로필이 있거나 작가로 가입하면 ARTIST, 아니면 FAN") String memberType,
            @Schema(description = "가입할 때 고른 유형 FAN/ARTIST") String signupType,
            @Schema(description = "ACTIVE/SUSPENDED/WITHDRAWN") String status,
            String countryCode,
            @Schema(description = "공개 인증 작가 배지 여부. 작가가 아니면 false") boolean verified,
            @Schema(description = "확정된 누적 경고 수. 작가가 아니면 0") int warningCount,
            @Schema(description = "모집·결제·제작 중인 공동제작 수. 작가가 아니면 null") Long activeProjectCount,
            @Schema(description = "취소를 뺀 뱃표 이력 수") long participationCount,
            String profileImageUrl,
            @Schema(description = "기간제 정지 종료 시각. 무기한·정지 없음은 null") LocalDateTime suspendedUntil,
            @Schema(description="NOT_SUBMITTED/PENDING/APPROVED/REJECTED/REVOKED. 팬 가입·미신청은 null") String artistStatus
    ) {}

    public record Counts(
            @Schema(description = "관리자 계정을 뺀 전체 회원 기록 수(탈퇴 포함)") long all,
            long fans,
            long artists,
            @Schema(description = "계정 정지 또는 작가 인증 해제가 현재 적용된 회원 수") long sanctioned,
            @Schema(description = "탈퇴 회원 수. 활동 계정 수와 분리해 표시") long withdrawn
    ) {}

    public record Detail(
            Long memberId,
            @Schema(description = "제재 버전. 정지·해제 요청의 expectedVersion으로 전달") long version,
            String nickname,
            String email,
            String memberType,
            String signupType,
            String status,
            String countryCode,
            String profileImageUrl,
            Long artistId,
            @Schema(description = "작가 승인 상태 NOT_SUBMITTED/PENDING/APPROVED/REJECTED/REVOKED. 팬 가입·미신청은 null")
            String artistStatus,
            Summary summary,
            @Schema(description = "가장 최근 결제 실패. 없으면 null") PaymentFailure latestPaymentFailure,
            @Schema(description = "작가 정보. 작가 프로필이 없으면 null") ArtistInfo artist,
            PaymentMethods paymentMethods,
            @Schema(description = "정지·해제·경고·인증 해제·내림·검토 중 신고를 최신순으로 합친 이력") List<Sanction> sanctions,
            List<Memo> adminMemos,
            LocalDateTime suspendedUntil,
            LocalDateTime joinedAt,
            @Schema(description = "회원 대상 신고 수. 현재 신고 모델은 회원 대상을 지원하지 않아 null") Long receivedReportCount
    ) {}

    public record Summary(
            @Schema(description = "모집·결제·제작 중인 공동제작 수. 작가가 아니면 null") Long activeProjectCount,
            @Schema(description = "발송 완료·실패·내림으로 끝난 공동제작 수. 작가가 아니면 null") Long finishedProjectCount,
            @Schema(description = "취소를 뺀 뱃표 이력 수") long participationCount,
            @Schema(description = "진행 중 뱃표 수(대기·결제 대기·출항 대기·제작·발송 완료 포함)") long activeParticipationCount,
            long proposalCount,
            @Schema(description = "실패 기록이 있는 결제 수") long paymentFailureCount
    ) {}

    public record PaymentFailure(Long paymentId, Long projectId, String projectTitle, String reason, LocalDateTime occurredAt) {}

    public record ArtistInfo(
            int warningCount,
            boolean verified,
            Artist.Channels channels,
            Performance performance,
            @Schema(description = "진행 중인 공동제작") List<ActiveProject> activeProjects
    ) {}

    public record Performance(
            long departedProjectCount,
            long failedProjectCount,
            long takenDownProjectCount,
            @Schema(description = "평가 코드의 긍정 기준 미확정으로 null") Integer schedulePositiveRate,
            @Schema(description = "평가 코드의 긍정 기준 미확정으로 null") Integer communicationPositiveRate
    ) {}

    public record ActiveProject(Long projectId, String title, String status, LocalDate expectedShippingDate,
                                @Schema(description = "제작 중이고 예상 발송일이 지났으면 true") boolean shippingDelayed) {}

    public record PaymentMethods(List<Card> cards, Wallet wallet) {}

    public record Card(String brand, String last4, boolean defaultCard) {}

    public record Wallet(String addressMasked, String balanceUsdc, String network) {}

    public record Sanction(
            @Schema(description = "SUSPENSION/SUSPENSION_LIFTED/SUSPENSION_EXPIRED/WARNING/VERIFICATION_REVOKED/PROJECT_TAKEN_DOWN/REPORT_RECEIVED")
            String type,
            String reason,
            @Schema(description = "PROCESSED 처리 완료 / IN_REVIEW 검토 중 신고") String status,
            @Schema(description = "ADMIN 관리자 조치 / SYSTEM 자동 처리 / null 접수") String actor,
            @Schema(description = "정지 기간 DAYS_7/DAYS_30/INDEFINITE. 정지가 아니면 null") String duration,
            LocalDateTime suspendedUntil,
            LocalDateTime occurredAt, Long actorId, String actorName
    ) {}

    public record Memo(Long memoId, String content, Long createdBy, String createdByName, LocalDateTime createdAt) {}

    public record Suspended(Long memberId, String status, LocalDateTime suspendedUntil, Long auditLogId,
                            @Schema(description = "회원 알림 접수 결과. 실제 도달 완료와 구분") Delivery delivery) {}

    public record Lifted(Long memberId, String status, LocalDateTime suspendedUntil, Long auditLogId) {}

    public record MemoCreated(Long memoId, Long memberId, Long createdBy, LocalDateTime createdAt) {}

    public record Delivery(
            @Schema(description = "앱 알림함 저장 결과 STORED") String inApp,
            @Schema(description = "이메일 발송 기록 상태 QUEUED/SENT/FAILED") String email
    ) {}
}
