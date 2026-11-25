package com.jogakbo.domain.project.service;

import com.jogakbo.domain.auth.service.SecretTokens;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.service.NotificationPublisher;
import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.project.dto.request.ProjectShipmentRequest;
import com.jogakbo.domain.project.entity.ProjectCountry;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.domain.project.repository.ProjectCountryRepository;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProjectShipmentService {
    private final ProjectStudioAccess access;
    private final ProjectCountryRepository countries;
    private final ParticipationRepository tickets;
    private final MemberRepository members;
    private final NotificationPublisher notifications;
    private final EntityManager entityManager;
    private final com.jogakbo.domain.settlement.service.SettlementCreator settlementCreator;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result ship(Long memberId, Long projectId, String countryCode, String key, ProjectShipmentRequest input) {
        var actor = access.artist(memberId, true);
        var project = access.lockOwned(projectId, actor.getId());
        if (key != null && !key.matches("[a-zA-Z0-9._:-]{1,128}")) {
            throw new InvalidInputException("Idempotency-Key: 형식을 확인해 주세요.");
        }
        String digest = key == null ? null : SecretTokens.hash(key);
        String carrier = input.carrier().strip();
        String number = input.trackingNumber().strip();
        String url = trackingUrl(input.trackingUrl());
        var destinations = countries.findAllByProjectIdOrderByCountryCode(projectId);
        var country = destinations.stream().filter(row -> row.getCountryCode().equals(countryCode))
                .findFirst().orElseThrow(ProjectStudioAccess::notFound);
        if (country.getShippedAt() != null) {
            if (digest == null || !digest.equals(country.getShipmentKey()) || !carrier.equals(country.getCarrier())
                    || !number.equals(country.getTrackingNumber()) || !Objects.equals(url, country.getTrackingUrl())) {
                throw conflict();
            }
            return result(country);
        }
        if (!project.canShip() || project.getVersion() != input.expectedVersion()) throw conflict();

        var paid = tickets.findPaidShipmentTickets(projectId);
        var targets = paid.stream().filter(ticket -> countryCode.equals(ticket.getCountryCode())
                && ticket.getStatus() == ParticipationStatus.PRODUCTION).toList();
        if (targets.isEmpty()) throw conflict();
        var eligible = paid.stream().map(Participation::getCountryCode).collect(Collectors.toSet());
        boolean all = destinations.stream().filter(row -> eligible.contains(row.getCountryCode())
                        && !countryCode.equals(row.getCountryCode())).allMatch(row -> row.getShippedAt() != null);
        var now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        country.ship(carrier, number, url, now, digest, targets.size(), all);
        targets.forEach(Participation::ship);
        if (all) {
            project.completeShipping();
            settlementCreator.createIfAbsent(project);
        } else {
            entityManager.lock(project, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        }
        for (Participation ticket : targets) {
            members.findById(ticket.getMemberId())
                    .filter(member -> member.getRole() == MemberRole.USER && member.getStatus() == MemberStatus.ACTIVE)
                    .ifPresent(member -> notifyShipment(ticket, project.getTitle()));
        }
        return result(country);
    }

    private void notifyShipment(Participation ticket, String projectTitle) {
        var notice = new NotificationPublisher.Notice(Notification.Type.ARTIST_UPDATE, Notification.TargetType.PARTICIPATION,
                ticket.getId(), NotificationPublisher.PushPreference.PARTICIPANT_UPDATE, null);
        notifications.publish(ticket.getMemberId(), notice, language -> new NotificationPublisher.Text(switch (language) {
            case "en" -> "Your project has shipped";
            case "ja" -> "共同制作の発送が完了しました";
            case "fil" -> "Naipadala na ang proyekto";
            default -> "공동제작 발송이 끝났어요";
        }, projectTitle));
    }

    private static Result result(ProjectCountry country) {
        boolean all = Boolean.TRUE.equals(country.getShipmentCompletedProject());
        return new Result(country.getProjectId(), country.getCountryCode(), "SHIPPED", country.getShippedAt(),
                all ? ProjectStatus.SHIPPED : ProjectStatus.PRODUCTION, country.getShipmentAffectedCount(), all);
    }

    private static String trackingUrl(String input) {
        if (input == null || input.isBlank()) return null;
        String url = input.strip();
        try {
            URI uri = URI.create(url);
            if (("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getUserInfo() == null) return url;
        } catch (IllegalArgumentException ignored) {
            // Invalid URLs share the standard validation response.
        }
        throw new InvalidInputException("trackingUrl: HTTP 또는 HTTPS 주소를 입력해 주세요.");
    }

    private static CustomException conflict() {
        return new CustomException(ProjectErrorCode.STUDIO_CONFLICT);
    }

    public record Result(@Schema(example = "21") Long projectId, @Schema(example = "JP") String countryCode,
                         @Schema(example = "SHIPPED") String shipmentStatus,
                         @Schema(example = "2027-01-12T14:20:00") LocalDateTime shippedAt,
                         @Schema(example = "PRODUCTION") ProjectStatus projectStatus,
                         @Schema(example = "13") int affectedParticipationCount,
                         @Schema(example = "false") boolean allCountriesShipped) {}
}
