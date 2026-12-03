package com.jogakbo.domain.project.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jogakbo.domain.artist.exception.ArtistApplicationErrorCode;
import com.jogakbo.domain.artist.repository.ArtistFollowRepository;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.auth.service.SecretTokens;
import com.jogakbo.domain.file.service.ProfileFileService;
import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.service.NotificationPublisher;
import com.jogakbo.domain.project.dto.request.ProjectRegistration;
import com.jogakbo.domain.project.dto.response.ProjectRegistered;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectCountry;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.domain.project.repository.ProjectCountryRepository;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.domain.proposal.service.ProposalPublication;
import com.jogakbo.domain.survey.entity.Survey;
import com.jogakbo.domain.survey.repository.SurveyRepository;
import com.jogakbo.domain.survey.service.SurveyResultNotifications;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import com.jogakbo.domain.common.exception.OperationErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProjectRegistrationService {
    private static final Set<String> INTRO_LANGUAGES = Set.of("ko", "ja", "en");
    private final MemberAccess access;
    private final ArtistRepository artists;
    private final ProjectRepository projects;
    private final SurveyRepository surveys;
    private final ProjectCountryRepository countries;
    private final ProjectShippingPolicies policies;
    private final ProfileFileService files;
    private final ArtistFollowRepository follows;
    private final NotificationPublisher notifications;
    private final SurveyResultNotifications surveyResults;
    private final ProposalPublication publication;
    private final ObjectMapper mapper;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProjectRegistered register(Long memberId, String key, ProjectRegistration input) {
        if (access.lockUser(memberId).getArtistStatus() != ArtistStatus.APPROVED) throw artistRequired();
        var artist = artists.findByMemberId(memberId).orElseThrow(ProjectRegistrationService::artistRequired);
        String hash = null;
        if (key != null) {
            if (!key.matches("[a-zA-Z0-9._:-]{1,128}")) throw new InvalidInputException("Idempotency-Key: 형식을 확인해 주세요.");
            key = SecretTokens.hash(key);
            hash = fingerprint(input);
            var saved = projects.findByArtistIdAndRegistrationKey(artist.getId(), key);
            if (saved.isPresent()) {
                if (!hash.equals(saved.get().getRegistrationHash())) {
                    throw new CustomException(ProjectErrorCode.STUDIO_CONFLICT);
                }
                return ProjectRegistered.from(saved.get());
            }
        }
        if (input.sourceAnalysisId() != null) {
            throw new CustomException(ProjectErrorCode.SOURCE_UNAVAILABLE);
        }
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        if (!input.fundingEndDate().isAfter(now.toLocalDate()) || input.fundingEndDate().getYear() > 9999) {
            throw new InvalidInputException("fundingEndDate: 모집 마감일은 미래 날짜여야 합니다.");
        }
        var fundingEnd = input.fundingEndDate().atTime(23, 59, 59);
        var paymentDeadline = input.paymentDeadline() == null ? null : input.paymentDeadline().truncatedTo(ChronoUnit.SECONDS);
        if (paymentDeadline != null && (!paymentDeadline.isAfter(fundingEnd) || paymentDeadline.getYear() > 9999)) {
            throw new InvalidInputException("paymentDeadline: 전체 결제 마감은 모집 마감 이후여야 합니다.");
        }
        if (paymentDeadline == null && fundingEnd.plusHours(Project.DEFAULT_PAYMENT_WINDOW_HOURS).getYear() > 9999) {
            throw new InvalidInputException("fundingEndDate: 기본 결제 기한을 설정할 수 있는 날짜를 선택해 주세요.");
        }
        var shippingDate = input.expectedShippingDate();
        if (shippingDate != null && (!Project.shipsAfter(shippingDate, Project.paymentEnd(fundingEnd, paymentDeadline))
                || shippingDate.getYear() > 9999)) {
            throw new InvalidInputException("expectedShippingDate: 예상 발송일은 결제 마감 날짜보다 뒤여야 합니다.");
        }
        if (Math.ceilDiv(input.goalAmount(), input.unitPrice()) > Integer.MAX_VALUE
                || input.goalAmount() > Long.MAX_VALUE / 100) {
            throw new InvalidInputException("goalAmount: 계산 가능한 목표 금액을 초과합니다.");
        }
        Survey source = input.sourceSurveyId() == null ? null : surveys.findLockedByIdAndArtistId(input.sourceSurveyId(), artist.getId())
                .filter(survey -> survey.getStatus() == Survey.Status.OPEN && survey.isClosed(now))
                .orElseThrow(() -> new CustomException(ProjectErrorCode.SOURCE_UNAVAILABLE));
        var sourceProposal = publication.lockForProject(input.sourceProposalId(), input.sourceSurveyId(), artist.getId());
        var policy = policies.lockCurrent();
        if (input.expectedOperationPolicyVersion() != null && input.expectedOperationPolicyVersion() != policy.version()) {
            throw new CustomException(OperationErrorCode.REGISTRATION_POLICY_CHANGED, Map.of("currentVersion", policy.version()));
        }
        var destinations = new LinkedHashSet<>(input.shipCountryCodes());
        if (destinations.size() != input.shipCountryCodes().size() || !policy.availableShipping().keySet().containsAll(destinations)) {
            throw new InvalidInputException("shipCountryCodes: 배송 정책이 설정된 국가를 중복 없이 선택해 주세요.");
        }
        if (new HashSet<>(input.imageFileIds()).size() != input.imageFileIds().size()) {
            throw new InvalidInputException("imageFileIds: 중복 사진을 등록할 수 없습니다.");
        }
        var imageUrls = input.imageFileIds().stream()
                .map(id -> files.findOwnedArtistImageUrl(memberId, id, "PROJECT_IMAGE")).toList();
        var goods = input.goodsInfo();
        var project = projects.save(Project.recruit(artist,
                new Project.Offer(input.unitPrice(), input.goalAmount(), input.maxQuantityPerPerson()),
                new Project.Schedule(now, fundingEnd, paymentDeadline, shippingDate),
                new Project.Goods(input.title().strip(), input.goodsType().name(), imageUrls, goods.size().strip(),
                        goods.material().strip(), goods.composition().strip(), input.kStory().strip(), introductions(input)),
                policy.version(), key, hash));
        countries.saveAll(destinations.stream()
                .map(code -> ProjectCountry.forProject(project.getId(), code, policy.shipping().get(code),policy.dutiesTaxRates().get(code))).toList());
        var notified = new LinkedHashSet<Long>();
        Long proposerId = publication.openedProject(sourceProposal, project.getId(), now);
        if (proposerId != null) notified.add(proposerId);
        if (source != null) {
            source.openAsProject(project);
            notified.addAll(surveyResults.projectOpened(source, project, proposerId));
        }
        notifyFollowers(project, notified);
        return ProjectRegistered.from(project);
    }

    private static Map<String, String> introductions(ProjectRegistration input) {
        Map<String, String> texts = input.introTexts();
        if (texts == null) return null;
        if (!INTRO_LANGUAGES.containsAll(texts.keySet())) {
            throw new InvalidInputException("introTexts: 한국어, 일본어, 영어만 지원합니다.");
        }
        return texts.entrySet().stream().filter(entry -> entry.getValue() != null)
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, entry -> entry.getValue().strip()));
    }

    private void notifyFollowers(Project project, Set<Long> notifiedRespondents) {
        Long artistId = project.getArtist().getId();
        var notice = new NotificationPublisher.Notice(Notification.Type.NEW_PROJECT, Notification.TargetType.PROJECT,
                project.getId(), NotificationPublisher.PushPreference.NEW_PROJECT, artistId);
        follows.findNewProjectRecipientIds(artistId).stream().filter(memberId -> !notifiedRespondents.contains(memberId))
                .forEach(memberId -> notifications.publish(memberId, notice,
                language -> new NotificationPublisher.Text(switch (language) {
                    case "en" -> "A new project is open";
                    case "ja" -> "新しい共同制作が始まりました";
                    case "fil" -> "Bukas na ang bagong proyekto";
                    default -> "새 공동제작이 열렸어요";
                }, project.getTitle())));
    }

    private String fingerprint(ProjectRegistration input) {
        try {
            return SecretTokens.hash(mapper.writer().with(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).writeValueAsString(input));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("공동제작 요청을 비교할 수 없습니다.", exception);
        }
    }

    private static CustomException artistRequired() {
        return new CustomException(ArtistApplicationErrorCode.APPROVED_ARTIST_REQUIRED);
    }
}
