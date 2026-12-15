package com.jogakbo.domain.participation.service;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.participation.entity.*;
import com.jogakbo.global.common.PageInfo;
import com.jogakbo.global.exception.*;
import com.jogakbo.domain.settlement.exception.SettlementErrorCode;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Pattern;

@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class AdminPaymentQueryService {
    public enum Bucket{ACTION_REQUIRED,PAYMENT_FAILED,REFUND,ALL}
    private final MemberAccess access;
    private final CardCheckoutService checkout;
    private final EntityManager em;
    private static final String PENDING_REFUND="(pay.status=com.jogakbo.domain.participation.entity.ParticipationPayment.Status.PAID and exists(select w.id from ModerationRefundWork w where w.projectId=p.id and w.status='POLICY_PENDING'))";
    private static final String REFUND_ACTION="exists(select r.id from PaymentRefund r where r.paymentId=pay.id and r.status in ('ACTION_REQUIRED','ACCOUNT_SUBMITTED'))";
    private static final String REFUND_ANY="exists(select r.id from PaymentRefund r where r.paymentId=pay.id)";
    private static final String ISSUE="(pay.lastFailureCode in ('CARD_APPROVAL_REVIEW','CARD_CANCELLATION_PENDING') and pay.status not in (com.jogakbo.domain.participation.entity.ParticipationPayment.Status.PAID,com.jogakbo.domain.participation.entity.ParticipationPayment.Status.REFUNDED))";
    private static final Pattern NUMBER=Pattern.compile("PAY-(\\d{8})-(\\d+)",Pattern.CASE_INSENSITIVE);

    public Map<String,Object> list(Long adminId,Bucket bucket,String keyword,int page,int size){
        access.findAdmin(adminId);String term=keyword==null?"":keyword.strip().toLowerCase(Locale.ROOT);
        String filter=switch(bucket){case ALL->"1=1";case ACTION_REQUIRED->"("+ISSUE+" or "+PENDING_REFUND+" or "+REFUND_ACTION+")";
            case PAYMENT_FAILED->"(pay.status=com.jogakbo.domain.participation.entity.ParticipationPayment.Status.FAILED or pay.lastFailedAt is not null)";
            case REFUND->"(pay.status=com.jogakbo.domain.participation.entity.ParticipationPayment.Status.REFUNDED or "+PENDING_REFUND+" or "+REFUND_ANY+")";};
        var match=NUMBER.matcher(term);Long numberId=null;LocalDateTime start=null,end=null;
        if(match.matches()){try{numberId=Long.parseLong(match.group(2));start=LocalDate.parse(match.group(1),DateTimeFormatter.BASIC_ISO_DATE).atStartOfDay();end=start.plusDays(1);}catch(RuntimeException ignored){numberId=null;}}
        String search=numberId!=null?"(pay.id=:numberId and pay.createdAt>=:start and pay.createdAt<:end)":
                "(:term='' or locate(:term,lower(m.nickname))>0 or locate(:term,lower(p.title))>0 or locate(:term,lower(pay.pgPaymentId))>0)";
        String base=" from ParticipationPayment pay, Participation t, Project p, Member m where t.id=pay.participationId and p.id=t.project.id and m.id=t.memberId and "+filter+" and "+search;
        var query=em.createQuery("select pay,t,m"+base+" order by pay.updatedAt desc,pay.id desc",Object[].class);
        var count=em.createQuery("select count(pay)"+base,Long.class);
        if(numberId!=null){for(var q:List.of(query,count))q.setParameter("numberId",numberId).setParameter("start",start).setParameter("end",end);}
        else{query.setParameter("term",term);count.setParameter("term",term);}
        long total=count.getSingleResult();var content=query.setFirstResult(Math.toIntExact((long)page*size)).setMaxResults(size).getResultStream().map(r->{
            var pay=(ParticipationPayment)r[0];var ticket=(Participation)r[1];var member=(Member)r[2];
            return map("paymentId",pay.getId(),"memberNickname",member.getNickname(),"projectTitle",ticket.getProject().getTitle(),"method",pay.getPaymentMethodType(),
                    "paymentStatus",pay.getStatus(),"refundStatus",refundStatus(pay,ticket.getProject().getId()),"totalAmount",pay.getTotalAmount(),"occurredAt",pay.getUpdatedAt(),"paymentNumber",number(pay),"checkoutState",CardCheckoutPolicy.state(ticket,pay,LocalDateTime.now()),"lastFailureCode",pay.getLastFailureCode());}).toList();
        var counts=new LinkedHashMap<String,Long>();
        for(var tab:Bucket.values()){
            String predicate=switch(tab){case ALL->"1=1";case ACTION_REQUIRED->"("+ISSUE+" or "+PENDING_REFUND+" or "+REFUND_ACTION+")";
                case PAYMENT_FAILED->"(pay.status=com.jogakbo.domain.participation.entity.ParticipationPayment.Status.FAILED or pay.lastFailedAt is not null)";
                case REFUND->"(pay.status=com.jogakbo.domain.participation.entity.ParticipationPayment.Status.REFUNDED or "+PENDING_REFUND+" or "+REFUND_ANY+")";};
            counts.put(tab.name(),em.createQuery("select count(pay) from ParticipationPayment pay, Participation t, Project p where t.id=pay.participationId and p.id=t.project.id and "+predicate,Long.class).getSingleResult());
        }
        return map("content",content,"pageInfo",new PageInfo(page,size,total,(int)Math.ceilDiv(total,size)),"counts",counts);
    }
    public Map<String,Object> detail(Long adminId,Long id){
        access.findAdmin(adminId);var pay=em.find(ParticipationPayment.class,id);if(pay==null)throw new CustomException(SettlementErrorCode.NOT_FOUND);
        var ticket=em.find(Participation.class,pay.getParticipationId());var member=em.find(Member.class,ticket.getMemberId());
        String refund=refundStatus(pay,ticket.getProject().getId());
        var row=em.createQuery("select r from PaymentRefund r where r.paymentId=:id",PaymentRefund.class).setParameter("id",id).getResultStream().findFirst().orElse(null);
        int refunded=pay.getStatus()==ParticipationPayment.Status.REFUNDED?pay.getTotalAmount():0;
        var attempts=new ArrayList<Map<String,Object>>();
        if(pay.getLastFailedAt()!=null)attempts.add(map("type","PAYMENT","status","FAILED","occurredAt",pay.getLastFailedAt(),"failureCode",pay.getLastFailureCode(),"pgPaymentId",pay.getPgPaymentId()));
        if(pay.getPaidAt()!=null)attempts.add(map("type","PAYMENT","status","COMPLETED","occurredAt",pay.getPaidAt(),"failureCode",null,"pgPaymentId",pay.getPgPaymentId()));
        if(row!=null&&row.getLastAttemptAt()!=null&&row.getLastErrorCode()!=null)attempts.add(map("type","REFUND","status","FAILED","occurredAt",row.getLastAttemptAt(),"failureCode",row.getLastErrorCode(),"pgPaymentId",pay.getPgPaymentId()));
        if(pay.getRefundedAt()!=null)attempts.add(map("type","REFUND","status","COMPLETED","occurredAt",pay.getRefundedAt(),"failureCode",null,"pgPaymentId",pay.getPgPaymentId()));
        var lastNotice=em.createQuery("select max(n.createdAt) from Notification n where n.memberId=:member and n.targetId=:ticket and n.targetType=:target and n.type=:type",LocalDateTime.class)
                .setParameter("member",member.getId()).setParameter("ticket",ticket.getId()).setParameter("target",Notification.TargetType.PARTICIPATION).setParameter("type",Notification.Type.PAYMENT_REQUEST).getSingleResult();
        return map("paymentId",id,"participationId",ticket.getId(),"projectId",ticket.getProject().getId(),"version",null,"member",map("memberId",member.getId(),"nickname",member.getNickname()),
                "method",pay.getPaymentMethodType(),"paymentStatus",pay.getStatus(),"paymentNumber",number(pay),
                "amounts",map("itemAmount",pay.getItemAmount(),"bundleShippingFee",pay.getBundleShippingFee(),"domesticShippingFee",pay.getDomesticShippingFee(),"dutiesAndTaxes",pay.getDutiesAndTaxes(),"paymentProcessingFee",null,"totalAmount",pay.getTotalAmount()),
                "charge",map("currency",pay.getChargeCurrency(),"amountMinor",pay.getChargeAmountMinor()),"paymentDeadline",pay.getPaymentDeadline(),
                "lastFailure",pay.getLastFailedAt()==null?null:map("code",pay.getLastFailureCode(),"message",pay.getLastFailureMessage(),"occurredAt",pay.getLastFailedAt()),"attempts",attempts,"retryCount",pay.getRetryCount(),
                "refund",refundBlock(row,refund,refunded,pay.getTotalAmount()),
                "wallet",map("available",false,"addressMasked",null),"ledger",map("txHash",pay.getTxHash(),"network",null,"confirmations",null,"blockNumber",null,"occurredAt",null,"transactionType",null,"amountUsdc",pay.getTotalAmountUsdc()==null?null:pay.getTotalAmountUsdc().toPlainString(),"status","INTEGRATION_PENDING","explorerUrl",null),
                "card",pay.getPaymentMethodType()==PaymentMethodType.CARD?checkout.adminReceiptCard(adminId,pay):null,
                "retry",map("remainingCount",0,"nextScheduledAt",null,"manualRetryAllowed",false),"lastFanNotificationAt",lastNotice,
                "refundQuote",map("available",false,"unavailableReason","INTEGRATION_PENDING","quoteId",null,"amountKrw",null,"amountUsdc",null,"rateKrwPerUsdc",null,"walletAddressMasked",null),"projectTitle",ticket.getProject().getTitle(),"countryCode",ticket.getCountryCode(),"quantity",ticket.getQuantity(),"checkoutState",CardCheckoutPolicy.state(ticket,pay,LocalDateTime.now()),"lastFailureCode",pay.getLastFailureCode(),"projectVersion",ticket.getProject().getVersion());
    }
    /** 환불 진행 블록. 계좌는 끝 4자리만 보여 준다. version은 계좌 요청·이체 완료의 expectedVersion. */
    private static Map<String,Object> refundBlock(PaymentRefund row,String status,int refunded,int total){
        var block=map("status",status,"refundedAmount",refunded,"remainingAmount",Math.max(0,total-refunded));
        if(row==null){block.put("refundId",null);return block;}
        block.put("refundId",row.getId());block.put("reason",row.getReason());block.put("attemptCount",row.getAttemptCount());
        block.put("maxAttempts",PaymentRefund.MAX_CARD_ATTEMPTS);block.put("nextAttemptAt",row.getNextAttemptAt());
        block.put("lastError",row.getLastErrorCode()==null?null:map("code",row.getLastErrorCode(),"message",row.getLastErrorMessage(),"occurredAt",row.getLastAttemptAt()));
        block.put("accountRequestedAt",row.getAccountRequestedAt());
        block.put("account",row.getAccountLast4()==null?null:map("bankName",row.getBankName(),"accountMasked",row.accountMasked(),"holderName",row.getHolderName(),"submittedAt",row.getAccountSubmittedAt()));
        block.put("completionMethod",row.getCompletionMethod());block.put("completedAt",row.getCompletedAt());
        block.put("allowedActions",switch(row.status()){case ACTION_REQUIRED,INTEGRATION_PENDING->List.of("REQUEST_ACCOUNT");case ACCOUNT_SUBMITTED->List.of("CONFIRM_BANK_REFUND");default->List.of();});
        block.put("version",row.getVersion());return block;
    }
    private String refundStatus(ParticipationPayment pay,Long project){
        var row=em.createQuery("select r.status from PaymentRefund r where r.paymentId=:id",String.class).setParameter("id",pay.getId()).getResultStream().findFirst();
        if(row.isPresent())return row.get();
        if(pay.getStatus()==ParticipationPayment.Status.REFUNDED)return "COMPLETED";
        if(pay.getStatus()!=ParticipationPayment.Status.PAID)return null;
        return em.createQuery("select count(w) from ModerationRefundWork w where w.projectId=:id and w.status='POLICY_PENDING'",Long.class).setParameter("id",project).getSingleResult()>0?"PENDING":null;
    }
    private static String number(ParticipationPayment pay){return "PAY-"+pay.getCreatedAt().format(DateTimeFormatter.BASIC_ISO_DATE)+"-"+String.format(Locale.ROOT,"%04d",pay.getId());}
    private static Map<String,Object> map(Object... pairs){var m=new LinkedHashMap<String,Object>();for(int i=0;i<pairs.length;i+=2)m.put((String)pairs[i],pairs[i+1]);return m;}
}
