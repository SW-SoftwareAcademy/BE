package com.jogakbo.domain.settlement.entity;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.global.common.BaseTimeEntity;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity @Getter @NoArgsConstructor(access=AccessLevel.PROTECTED)
@Table(name="settlements",uniqueConstraints=@UniqueConstraint(name="uk_settlement_project",columnNames="project_id"),
        indexes={@Index(name="ix_settlement_artist",columnList="artist_id,status"),@Index(name="ix_settlement_due",columnList="status,due_at,id")})
public class Settlement extends BaseTimeEntity {
    public static final BigDecimal FEE_RATE=new BigDecimal("0.1000");
    public static final int CARD_SETTLEMENT_DAYS=3;
    public enum Status{WAITING,ON_HOLD,COMPLETED}
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(nullable=false) private Long projectId;
    @Column(nullable=false) private Long artistId;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR) @Column(nullable=false,length=20) private Status status;
    private long version;
    @Column(nullable=false,precision=5,scale=4) private BigDecimal feeRate;
    private int cardPaymentCount;
    private long cardQuantity;
    private long cardGross;
    private long cardFee;
    private long cardNet;
    private LocalDateTime cardPaidAt;
    private int usdcPaymentCount;
    private long usdcQuantity;
    private long usdcGross;
    private long usdcFee;
    private long usdcNet;
    @Column(nullable=false,length=30) private String usdcPayoutStatus;
    @Column(precision=18,scale=6) private BigDecimal usdcPayoutAmount;
    @Column(length=100) private String usdcTxHash;
    private LocalDateTime usdcPaidAt;
    private long paidQuantity;
    private Integer unitPriceSnapshot;
    private LocalDateTime departedAt;
    @Column(nullable=false) private LocalDateTime allCountriesShippedAt;
    @Column(nullable=false) private LocalDateTime dueAt;
    @Column(length=500) private String holdReason;
    private Long heldBy;
    private LocalDateTime heldAt;
    private Long completedBy;
    private LocalDateTime completedAt;
    @Column(length=30) private String payoutBankName;
    @Column(length=24) private String payoutAccountMasked;
    @Column(length=30) private String payoutHolderName;
    private Long payoutAccountVersion;
    private LocalDateTime accountRequestedAt;

    public Settlement(Project project,Totals card,Totals usdc,Integer unit,LocalDateTime shippedAt) {
        projectId=project.getId();artistId=project.getArtist().getId();status=Status.WAITING;feeRate=FEE_RATE;
        cardPaymentCount=card.count();cardQuantity=card.quantity();cardGross=card.gross();cardFee=fee(cardGross);cardNet=cardGross-cardFee;
        usdcPaymentCount=usdc.count();usdcQuantity=usdc.quantity();usdcGross=usdc.gross();usdcFee=fee(usdcGross);usdcNet=usdcGross-usdcFee;
        usdcPayoutStatus="INTEGRATION_PENDING";paidQuantity=Math.addExact(cardQuantity,usdcQuantity);unitPriceSnapshot=unit;
        departedAt=project.getDepartedAt();allCountriesShippedAt=shippedAt;
        // Existing project-country timestamps use the application's local business time (Asia/Seoul).
        dueAt=shippedAt.toLocalDate().plusDays(CARD_SETTLEMENT_DAYS).atTime(23,59,59);
    }
    private static long fee(long gross) { return BigDecimal.valueOf(gross).multiply(FEE_RATE).longValue(); }
    public void hold(String reason,Long admin,LocalDateTime now){status=Status.ON_HOLD;holdReason=reason;heldBy=admin;heldAt=now;version++;}
    public void complete(ArtistPayoutAccount account,Long admin,LocalDateTime paid,LocalDateTime now){
        status=Status.COMPLETED;cardPaidAt=paid;completedBy=admin;completedAt=now;
        payoutBankName=account.getBankName();payoutAccountMasked=account.masked();payoutHolderName=account.getHolderName();payoutAccountVersion=account.getVersion();version++;
    }
    public void requested(LocalDateTime now){accountRequestedAt=now;version++;}
    public void releaseHold(){status=Status.WAITING;holdReason=null;heldBy=null;heldAt=null;version++;}
    /** 체인 지급 사실을 USDC 구간에만 반영한다. 카드 정산 금액·수수료·입금 기록은 유지한다. */
    public void recordEscrowPayout(int count,long quantity,long gross,BigDecimal paid,String payoutStatus,
                                   LocalDateTime paidAt,String hash) {
        usdcPaymentCount=count;usdcQuantity=quantity;usdcGross=gross;usdcFee=0;usdcNet=gross;
        usdcPayoutAmount=paid;usdcPayoutStatus=payoutStatus;usdcPaidAt=paidAt;usdcTxHash=hash;
        paidQuantity=Math.addExact(cardQuantity,usdcQuantity);
        if(cardPaymentCount==0 && "COMPLETED".equals(payoutStatus) && status==Status.WAITING) {
            status=Status.COMPLETED;completedAt=paidAt;
        }
        version++;
    }
    public record Totals(int count,long quantity,long gross){}
}
