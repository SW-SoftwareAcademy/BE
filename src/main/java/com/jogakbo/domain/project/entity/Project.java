package com.jogakbo.domain.project.entity;

import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.DialectOverride;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.OptimisticLock;
import org.hibernate.dialect.MySQLDialect;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Getter
@Entity
@jakarta.persistence.EntityListeners(com.jogakbo.domain.translation.service.TranslationEntityListener.class)
@Table(name = "projects", uniqueConstraints = @UniqueConstraint(
        name = "uk_project_registration", columnNames = {"artist_id", "registration_key"}))
@Check(name = "ck_projects_price_tiers_nonempty", constraints =
        Project.PRICE_TIERS_OPTIONAL + " OR (price_tiers IS JSON ARRAY AND price_tiers <> JSON '[]')")
@DialectOverride.Check(dialect = MySQLDialect.class, override = @Check(name = "ck_projects_price_tiers_nonempty",
        constraints = Project.PRICE_TIERS_OPTIONAL + " OR (JSON_TYPE(price_tiers) = 'ARRAY' AND JSON_LENGTH(price_tiers) > 0)"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Project extends BaseTimeEntity {
    public static final int DEFAULT_PAYMENT_WINDOW_HOURS = 48;
    private static final ZoneId SHIPPING_ZONE = ZoneId.of("Asia/Seoul");
    static final String PRICE_TIERS_OPTIONAL =
            "status NOT IN ('RECRUITING', 'PAYMENT', 'PRODUCTION', 'SHIPPED', 'FAILED')";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "artist_id", nullable = false)
    private Artist artist;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(nullable = false, length = 20)
    private String goodsType;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private ProjectStatus status;

    private int goalQuantity;
    private Long goalAmount;
    private int currentQuantity;
    private Integer paymentCapacityQuantity;
    private Integer maxQuantityPerPerson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private List<PriceTier> priceTiers;
    private Integer finalUnitPrice;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> imageUrls;

    @Column(nullable = false)
    private LocalDateTime fundingStartAt;

    @Column(nullable = false)
    private LocalDateTime fundingEndAt;

    private LocalDateTime paymentOpenedAt;
    private LocalDateTime paymentCompletedAt;
    private LocalDateTime paymentDeadline;
    private LocalDateTime departedAt;
    private LocalDateTime productionStartedAt;
    private LocalDateTime productionCompletedAt;
    private LocalDateTime failureDecisionPendingAt;
    private LocalDateTime sampleCompletedAt;
    private LocalDate expectedShippingDate;

    @Column(length = 100)
    private String goodsSummary;
    @Column(length = 100)
    private String goodsSize;
    @Column(length = 100)
    private String goodsMaterial;
    @Column(length = 255)
    private String goodsComposition;
    @Column(columnDefinition = "TEXT")
    private String kStory;

    private boolean dutiesIncluded;
    @OptimisticLock(excluded = true)
    private int likeCount;
    @Column(length = 30)
    private String failureReason;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, String> introTexts;
    private Long operationPolicyVersion;
    @Column(length = 128)
    private String registrationKey;
    @Column(length = 64)
    private String registrationHash;
    @Version
    @ColumnDefault("0")
    private long version;

    public static Project recruit(Artist artist, Offer offer, Schedule schedule, Goods goods,
                                  long policyVersion, String key, String hash) {
        Project project = new Project();
        project.artist = artist;
        project.title = goods.title();
        project.goodsType = goods.type();
        project.status = ProjectStatus.RECRUITING;
        project.goalAmount = offer.goalAmount();
        project.goalQuantity = Math.toIntExact(Math.ceilDiv(offer.goalAmount(), offer.unitPrice()));
        project.maxQuantityPerPerson = offer.maxQuantityPerPerson();
        project.priceTiers = List.of(new PriceTier(1, offer.unitPrice()));
        project.imageUrls = List.copyOf(goods.images());
        project.fundingStartAt = schedule.start();
        project.fundingEndAt = schedule.end();
        project.paymentDeadline = schedule.paymentDeadline();
        project.expectedShippingDate = schedule.expectedShippingDate();
        project.goodsSize = goods.size();
        project.goodsMaterial = goods.material();
        project.goodsComposition = goods.composition();
        project.kStory = goods.story();
        project.introTexts = goods.introductions();
        project.operationPolicyVersion = policyVersion;
        project.registrationKey = key;
        project.registrationHash = hash;
        return project;
    }

    public void adjustBoardedQuantity(int delta) {
        currentQuantity = Math.addExact(currentQuantity, delta);
        if (currentQuantity < 0) {
            throw new IllegalStateException("공동제작 탑승 수량이 음수가 될 수 없습니다.");
        }
    }

    public void openPayment(LocalDateTime now) {
        finalUnitPrice = priceAt(currentQuantity);
        paymentCapacityQuantity = currentQuantity;
        status = ProjectStatus.PAYMENT;
        paymentOpenedAt = now;
        if (paymentDeadline == null) {
            paymentDeadline = now.plusHours(DEFAULT_PAYMENT_WINDOW_HOURS);
        }
        if (!paymentDeadline.isAfter(now)) {
            throw new IllegalStateException("전체 결제 기한은 모집 마감 이후여야 합니다.");
        }
    }

    public void completePayment(LocalDateTime now) {
        paymentCompletedAt = now;
    }

    public boolean canCompletePayment(LocalDateTime now) {
        return paymentCompletedAt == null && paymentOpenedAt != null && paymentDeadline != null && !now.isBefore(paymentDeadline)
                && (status == ProjectStatus.PAYMENT || (status == ProjectStatus.FAILED
                && failureDecisionPendingAt != null && "PAYMENT_INCOMPLETE".equals(failureReason)));
    }

    public void acceptPaymentShortfall(LocalDateTime now) {
        reopen(ProjectStatus.PAYMENT);
        completePayment(now);
    }

    public boolean isReadyForProduction() {
        return status == ProjectStatus.PAYMENT && paymentCompletedAt != null;
    }

    public void startProduction(LocalDateTime now) {
        status = ProjectStatus.PRODUCTION;
        productionStartedAt = now;
    }

    public void completeSample(LocalDateTime now) {
        sampleCompletedAt = now;
    }

    public void completeProduction(LocalDateTime now) {
        productionCompletedAt = now;
        departedAt = now;
    }

    public boolean canShip() {
        return status == ProjectStatus.PRODUCTION && productionCompletedAt != null && sampleCompletedAt != null;
    }

    public void completeShipping() {
        status = ProjectStatus.SHIPPED;
    }

    public void takeDown() { status = ProjectStatus.TAKEN_DOWN; }

    public void awaitFailureDecision(String reason, LocalDateTime now) {
        status = ProjectStatus.FAILED;
        failureReason = reason;
        failureDecisionPendingAt = now;
    }

    public void confirmFailure() {
        failureDecisionPendingAt = null;
    }

    public void extendRecruitment(LocalDateTime deadline) {
        if (paymentDeadline != null) {
            paymentDeadline = deadline.plus(Duration.between(fundingEndAt, paymentDeadline));
        }
        fundingEndAt = deadline;
        reopen(ProjectStatus.RECRUITING);
    }

    public void extendPayment(LocalDateTime deadline) {
        paymentDeadline = deadline;
        reopen(ProjectStatus.PAYMENT);
    }

    /** 전체 결제 마감. 아직 정하지 않았으면 모집 마감에 기본 결제 기간을 더한다. */
    public static LocalDateTime paymentEnd(LocalDateTime fundingEnd, LocalDateTime paymentDeadline) {
        return paymentDeadline != null ? paymentDeadline : fundingEnd.plusHours(DEFAULT_PAYMENT_WINDOW_HOURS);
    }

    /** 예상 발송일은 전체 결제 마감 날짜보다 뒤여야 한다. */
    public static boolean shipsAfter(LocalDate shippingDate, LocalDateTime paymentEnd) {
        return shippingDate.isAfter(shippingCalendarDate(paymentEnd));
    }

    /** 안전결제 발송 기한이 한국 시간이라 발송일과 비교하는 날짜도 서버 시간대와 상관없이 한국 시간으로 정한다. */
    public static LocalDate shippingCalendarDate(LocalDateTime serverTime) {
        return serverTime.atZone(ZoneId.systemDefault()).withZoneSameInstant(SHIPPING_ZONE).toLocalDate();
    }

    /** 제작을 시작하기 전(모집 · 결제 · 연장 결정 대기)에만 예상 발송일을 바꾼다. */
    public boolean canChangeShippingDate() {
        return status == ProjectStatus.RECRUITING || status == ProjectStatus.PAYMENT
                || (status == ProjectStatus.FAILED && failureDecisionPendingAt != null);
    }

    public void changeExpectedShippingDate(LocalDate date) {
        expectedShippingDate = date;
    }

    private void reopen(ProjectStatus reopenedStatus) {
        status = reopenedStatus;
        failureReason = null;
        failureDecisionPendingAt = null;
    }

    public boolean isAcceptingWaitlist(LocalDateTime now) {
        return status == ProjectStatus.PAYMENT && paymentCompletedAt == null && paymentDeadline != null && now.isBefore(paymentDeadline);
    }

    public void capturePaymentCapacity() {
        if (paymentCapacityQuantity == null) {
            paymentCapacityQuantity = currentQuantity;
        }
    }

    public void incrementLikeCount() {
        likeCount++;
    }

    public void decrementLikeCount() {
        if (likeCount > 0) {
            likeCount--;
        }
    }

    public List<String> getImageUrls() {
        return Objects.requireNonNullElse(imageUrls, List.of());
    }

    public List<PriceTier> getPriceTiers() {
        return priceTiers.stream().sorted(Comparator.comparingInt(PriceTier::fromQuantity)).toList();
    }

    public int getUnitPrice() {
        if (finalUnitPrice != null) {
            return finalUnitPrice;
        }
        return priceAt(currentQuantity);
    }

    public long getFundedAmount() {
        return (long) currentQuantity * getUnitPrice();
    }

    public long getGoalAmount() {
        return goalAmount != null ? goalAmount : (long) goalQuantity * priceAt(goalQuantity);
    }

    public boolean hasReachedGoal() {
        return getFundedAmount() >= getGoalAmount();
    }

    public long getAchievementRate() {
        return BigDecimal.valueOf(getFundedAmount()).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(getGoalAmount()), 0, RoundingMode.HALF_UP).longValueExact();
    }

    public int priceAt(int quantity) {
        List<PriceTier> tiers = getPriceTiers();
        int price = tiers.getFirst().unitPrice();
        for (PriceTier tier : tiers) {
            if (tier.fromQuantity() > quantity) {
                break;
            }
            price = tier.unitPrice();
        }
        return price;
    }

    public record PriceTier(int fromQuantity, int unitPrice) {}
    public record Offer(int unitPrice, long goalAmount, Integer maxQuantityPerPerson) {}
    public record Schedule(LocalDateTime start, LocalDateTime end, LocalDateTime paymentDeadline,
                           LocalDate expectedShippingDate) {}
    public record Goods(String title, String type, List<String> images, String size, String material,
                        String composition, String story, Map<String, String> introductions) {}
}
