package com.jogakbo.domain.participation.entity;

import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.global.common.BaseTimeEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

@Getter
@Entity
@Table(name = "participations", indexes = {
        @Index(name = "idx_participations_member_status", columnList = "member_id,status,id"),
        @Index(name = "idx_participations_project_status", columnList = "project_id,status,waiting_number"),
        @Index(name = "idx_participations_member_project", columnList = "member_id,project_id,status")
}, uniqueConstraints = {
        @UniqueConstraint(name = "uk_participations_boarding_number", columnNames = {"project_id", "boarding_number"}),
        @UniqueConstraint(name = "uk_participations_waiting_number", columnNames = {"project_id", "country_code", "waiting_number"})
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Participation extends BaseTimeEntity {
    public static final int PERSONAL_PAYMENT_WINDOW_HOURS = 24;
    public enum Type { BOARDING, WAITING }
    public enum ClosureReason { USER_CANCELLED, PAYMENT_EXPIRED, RECRUIT_FAILED, WAITING_ENDED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @Column(nullable = false)
    private Long memberId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "participation_type", length = 10, nullable = false)
    private Type type;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 30, nullable = false)
    private ParticipationStatus status;
    private Integer boardingNumber;
    private Integer waitingNumber;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 2, nullable = false)
    private String countryCode;

    @Column(nullable = false)
    private int quantity;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 10, nullable = false)
    private PaymentMethodType paymentMethodType;
    private Long cardId;
    private Long addressId;
    private Long estimatedAmount;

    @JdbcTypeCode(SqlTypes.JSON)
    private Estimate estimatedBreakdown;

    @Column(nullable = false)
    private LocalDateTime boardedAt;
    @Column(name = "seat_assigned_at")
    private LocalDateTime promotedAt;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 30)
    private ClosureReason closureReason;
    private LocalDateTime closedAt;
    private LocalDateTime receivedAt;

    public static Participation create(Project project, Long memberId, String countryCode, int quantity,
                                       PaymentMethodType method, Long cardId, Long addressId, Estimate estimate,
                                       Integer boardingNumber, Integer waitingNumber, LocalDateTime now) {
        var ticket = new Participation();
        ticket.project = project;
        ticket.memberId = memberId;
        ticket.countryCode = countryCode;
        ticket.quantity = quantity;
        ticket.paymentMethodType = method;
        ticket.cardId = cardId;
        ticket.addressId = addressId;
        ticket.estimatedBreakdown = estimate;
        ticket.estimatedAmount = estimate.totalAmount();
        ticket.boardingNumber = boardingNumber;
        ticket.waitingNumber = waitingNumber;
        ticket.type = waitingNumber == null ? Type.BOARDING : Type.WAITING;
        ticket.status = waitingNumber == null ? ParticipationStatus.BOARDING : ParticipationStatus.WAITING;
        ticket.boardedAt = now;
        return ticket;
    }

    public void acknowledgePayment() {
        status = ParticipationStatus.DEPARTURE_PENDING;
    }

    public void startProduction() {
        status = ParticipationStatus.PRODUCTION;
    }

    public void ship() {
        status = ParticipationStatus.SHIPPED;
    }

    public void openPayment() {
        status = ParticipationStatus.PAYMENT_PENDING;
    }

    public LocalDateTime defaultPaymentDeadline() {
        LocalDateTime personalDeadline = maximumPersonalPaymentDeadline();
        LocalDateTime overallDeadline = project.getPaymentDeadline();
        if (personalDeadline == null) {
            return overallDeadline;
        }
        return overallDeadline != null && overallDeadline.isBefore(personalDeadline)
                ? overallDeadline : personalDeadline;
    }

    public LocalDateTime maximumPersonalPaymentDeadline() {
        LocalDateTime assignedAt = promotedAt == null ? project.getPaymentOpenedAt() : promotedAt;
        return assignedAt == null ? null : assignedAt.plusHours(PERSONAL_PAYMENT_WINDOW_HOURS);
    }

    public ParticipationStatus displaySourceStatus() {
        if (project.getFailureDecisionPendingAt() != null) {
            return switch (status) {
                case BOARDING, DEPARTURE_PENDING -> ParticipationStatus.RECRUIT_FAILED;
                case PAYMENT_PENDING -> ParticipationStatus.EXPIRED;
                case WAITING -> ParticipationStatus.WAITING_ENDED;
                default -> status;
            };
        }
        return status;
    }

    public void promote(int number, LocalDateTime now) {
        type = Type.BOARDING;
        status = ParticipationStatus.PAYMENT_PENDING;
        boardingNumber = number;
        promotedAt = now;
    }

    public void cancel(LocalDateTime now) {
        status = ParticipationStatus.CANCELLED;
        closureReason = ClosureReason.USER_CANCELLED;
        closedAt = now;
    }

    public void close(ParticipationStatus state, ClosureReason reason, LocalDateTime now) {
        status = state;
        closureReason = reason;
        closedAt = now;
    }

    public void receive(LocalDateTime now) {
        status = ParticipationStatus.RECEIVED;
        receivedAt = now;
    }

    public Integer visibleBoardingNumber() {
        return status == ParticipationStatus.CANCELLED ? null : boardingNumber;
    }

    public Integer visibleWaitingNumber() {
        return type == Type.WAITING && status != ParticipationStatus.CANCELLED ? waitingNumber : null;
    }

    public record Estimate(long itemAmount, long bundleShippingFee, int shippingTierQuantity,
                           int domesticShippingFee, Long dutiesAndTaxes, long totalAmount) {}
}
