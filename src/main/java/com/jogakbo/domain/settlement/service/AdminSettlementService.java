package com.jogakbo.domain.settlement.service;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.common.entity.OperationAuditLog;
import com.jogakbo.domain.member.entity.*;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.exception.NotificationErrorCode;
import com.jogakbo.domain.notification.service.*;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.settlement.dto.request.SettlementRequests.*;
import com.jogakbo.domain.settlement.entity.*;
import com.jogakbo.domain.settlement.exception.SettlementErrorCode;
import com.jogakbo.global.common.IdempotencyKeys;
import com.jogakbo.global.exception.*;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.*;
import java.util.*;
import static com.jogakbo.domain.settlement.service.SettlementQueryService.map;

@Service @RequiredArgsConstructor
public class AdminSettlementService {
    private final MemberAccess access;
    private final MemberRepository members;
    private final PayoutAccountService accounts;
    private final NotificationPublisher notifications;
    private final OperationEmailService emails;
    private final ObjectMapper json;
    private final EntityManager em;

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> confirm(Long adminId,Long id,String key,Confirm input){
        if(key==null)throw new InvalidInputException("Idempotency-Key: 필수입니다.");
        var locked=lock(adminId,id,false);var s=locked.settlement();var admin=locked.admin();
        String hash=IdempotencyKeys.hashKey(key);String fp=IdempotencyKeys.fingerprint(json,"CONFIRM",id,input);
        var replay=replay(adminId,hash,fp,false);if(replay!=null)return replay;
        var now=LocalDateTime.now();var paid=input.paidAt()==null?now:input.paidAt();
        if(!Boolean.TRUE.equals(input.bankTransferConfirmed())||paid.isAfter(now))throw new InvalidInputException("paidAt: 미래 시각은 입력할 수 없습니다. 이체 확인이 필요합니다.");
        check(s,input.expectedVersion(),false);
        var account=accounts.find(s.getArtistId());if(account==null || s.getCardNet()<=0)throw conflict(false);
        String before=s.getStatus().name();s.complete(account,adminId,paid,now);
        var delivery=notify(locked.owner(),s,"COMPLETED",null);
        var audit=audit(admin,s,"BANK_PAYOUT_CONFIRMED",before,null,delivery);
        var result=map("settlementId",id,"bankPayoutAmount",s.getCardNet(),"bankPaidAt",paid,"status",s.getStatus(),"auditLogId",audit.getId(),"version",s.getVersion());
        store(adminId,s,"CONFIRM",hash,fp,result,now);return result;
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> hold(Long adminId,Long id,String key,Hold input){
        var l=lock(adminId,id,false);var s=l.settlement();String hash=IdempotencyKeys.hashKey(key),fp=IdempotencyKeys.fingerprint(json,"HOLD",id,input);
        var replay=replay(adminId,hash,fp,false);if(replay!=null)return replay;
        check(s,input.expectedVersion(),false);if(s.getStatus()!=Settlement.Status.WAITING)throw conflict(false);
        var now=LocalDateTime.now();String before=s.getStatus().name();s.hold(input.reason().strip(),adminId,now);
        var delivery=notify(l.owner(),s,"ON_HOLD",s.getHoldReason());audit(l.admin(),s,"SETTLEMENT_HELD",before,s.getHoldReason(),delivery);
        var result=map("settlementId",id,"status",s.getStatus(),"holdReason",s.getHoldReason(),"heldAt",now,"version",s.getVersion());
        store(adminId,s,"HOLD",hash,fp,result,now);return result;
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> requestAccount(Long adminId,Long id,String key,AccountRequest input){
        var l=lock(adminId,id,true);var s=l.settlement();String hash=IdempotencyKeys.hashKey(key),fp=IdempotencyKeys.fingerprint(json,"ACCOUNT_REQUEST",id,input);
        var replay=replay(adminId,hash,fp,true);if(replay!=null)return replay;
        check(s,input.expectedVersion(),true);var now=LocalDateTime.now();
        if(accounts.find(s.getArtistId())!=null)throw conflict(true);
        if(s.getAccountRequestedAt()!=null&&now.isBefore(s.getAccountRequestedAt().plusHours(24)))
            throw new com.jogakbo.domain.auth.exception.RetryAfterException(SettlementErrorCode.ACCOUNT_REQUEST_COOLDOWN,
                    Duration.between(now,s.getAccountRequestedAt().plusHours(24)).toSeconds(),
                    map("reason","COOLDOWN","nextAvailableAt",s.getAccountRequestedAt().plusHours(24)));
        s.requested(now);var delivery=notify(l.owner(),s,"ACCOUNT_REQUEST",null);audit(l.admin(),s,"PAYOUT_ACCOUNT_REQUESTED",s.getStatus().name(),null,delivery);
        var result=map("notificationId",delivery.get("notificationId"),"artistId",s.getArtistId(),"target",map("type","PAYOUT_ACCOUNT","id",s.getArtistId()),"version",s.getVersion());
        store(adminId,s,"ACCOUNT_REQUEST",hash,fp,result,now);return result;
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> releaseHold(Long adminId,Long id,String key,Hold input){
        if(key==null)throw new InvalidInputException("Idempotency-Key: 필수입니다.");
        var l=lock(adminId,id,false);var s=l.settlement();
        String hash=IdempotencyKeys.hashKey(key),fp=IdempotencyKeys.fingerprint(json,"RELEASE_HOLD",id,input);
        var replay=replay(adminId,hash,fp,false);if(replay!=null)return replay;
        check(s,input.expectedVersion(),false);
        if(s.getStatus()!=Settlement.Status.ON_HOLD)throw conflict(false);
        var now=LocalDateTime.now();String reason=input.reason().strip();s.releaseHold();
        var delivery=notify(l.owner(),s,"RELEASED",reason);
        var log=audit(l.admin(),s,"SETTLEMENT_HOLD_RELEASED","ON_HOLD",reason,delivery);
        var result=map("settlementId",id,"status",s.getStatus(),"reason",reason,"releasedAt",now,"auditLogId",log.getId(),"version",s.getVersion());
        store(adminId,s,"RELEASE_HOLD",hash,fp,result,now);return result;
    }
    private Locked lock(Long adminId,Long id,boolean accountRequest){
        Member admin=access.lockAdmin(adminId);var s=em.find(Settlement.class,id);
        if(s==null)throw new CustomException(accountRequest?NotificationErrorCode.TARGET_NOT_FOUND:SettlementErrorCode.NOT_FOUND);
        Project p=em.find(Project.class,s.getProjectId());
        Member owner=members.findLockedById(p.getArtist().getMember().getId()).orElseThrow();
        em.lock(p.getArtist(),LockModeType.PESSIMISTIC_WRITE);em.lock(p,LockModeType.PESSIMISTIC_WRITE);
        em.refresh(s,LockModeType.PESSIMISTIC_WRITE);return new Locked(admin,owner,s);
    }
    private Map<String,Object> replay(Long actor,String hash,String fp,boolean accountRequest){
        if(hash==null)return null;
        var prior=em.createQuery("select o from SettlementOperation o where o.actorId=:actor and o.keyHash=:key",SettlementOperation.class)
                .setParameter("actor",actor).setParameter("key",hash).getResultStream().findFirst();
        if(prior.isEmpty())return null;if(!prior.get().getFingerprint().equals(fp))throw conflict(accountRequest);return prior.get().getResponse();
    }
    private void check(Settlement s,long version,boolean accountRequest){if(s.getVersion()!=version||s.getStatus()==Settlement.Status.COMPLETED)throw conflict(accountRequest);}
    private void store(Long actor,Settlement s,String action,String hash,String fp,Map<String,Object> result,LocalDateTime now){
        // Store JSON primitives so JDBC replay and the initial HTTP response serialize identically.
        @SuppressWarnings("unchecked") Map<String,Object> persisted=json.convertValue(result,Map.class);
        em.persist(new SettlementOperation(s.getId(),actor,action,hash,fp,persisted,now));
    }
    private Map<String,Object> notify(Member owner,Settlement s,String event,String reason){
        var project=em.find(Project.class,s.getProjectId());
        String projectTitle=project==null?"#"+s.getProjectId():project.getTitle();
        var text=text(owner.getPreferredLanguage(),event,reason,s,projectTitle);Long notification=null;
        if(owner.getRole()==MemberRole.USER && owner.getStatus()==MemberStatus.ACTIVE){
            notification=notifications.publish(owner.getId(),new NotificationPublisher.Notice(Notification.Type.SETTLEMENT_NOTICE,
                    "ACCOUNT_REQUEST".equals(event)?Notification.TargetType.PAYOUT_ACCOUNT:Notification.TargetType.SETTLEMENT,
                    "ACCOUNT_REQUEST".equals(event)?s.getArtistId():s.getId(),NotificationPublisher.PushPreference.GENERAL,null),lang->text(lang,event,reason,s,projectTitle));}
        var email=emails.queue(owner.getId(),"SETTLEMENT_"+event,s.getId(),text.title(),text.body());
        return map("notificationId",notification,"inApp",notification==null?"SKIPPED":"STORED","email",email.getStatus().name(),"emailId",email.getId());
    }
    private OperationAuditLog audit(Member admin,Settlement s,String action,String before,String reason,Map<String,Object> delivery){
        var log=OperationAuditLog.operation("SETTLEMENT",action,"SETTLEMENT",s.getId(),"정산 "+s.getId(),admin.getId(),admin.getNickname(),action,reason,
                map("status",before),map("status",s.getStatus(),"cardNet",s.getCardNet(),"accountMasked",s.getPayoutAccountMasked()),delivery,null);
        em.persist(log);return log;
    }
    private static NotificationPublisher.Text text(String lang,String event,String reason,Settlement settlement,String projectTitle){
        String title=switch(lang){
            case "en"->switch(event){case "COMPLETED"->"Bank payout completed";case "ON_HOLD"->"Settlement on hold";default->"Register your payout account";};
            case "ja"->switch(event){case "COMPLETED"->"振込が完了しました";case "ON_HOLD"->"精算を保留しています";default->"振込先を登録してください";};
            case "fil"->switch(event){case "COMPLETED"->"Nakumpleto ang bank payout";case "ON_HOLD"->"Nakahold ang settlement";default->"Irehistro ang payout account";};
            default->switch(event){case "COMPLETED"->"정산 입금이 완료됐어요";case "ON_HOLD"->"정산이 보류됐어요";default->"정산 받을 계좌를 등록해 주세요";};};
        if("RELEASED".equals(event))title=switch(lang){case "en"->"Settlement hold released";case "ja"->"精算の保留を解除しました";case "fil"->"Inalis ang hold sa settlement";default->"정산 보류가 해제됐어요";};
        String body=reason==null?title:reason;
        if("COMPLETED".equals(event)) {
            String amount=String.format(Locale.US,"%,d KRW",settlement.getCardNet());
            body=switch(lang) {
                case "en" -> "Project "+projectTitle+" / Settlement #"+settlement.getId()+": "+amount+" paid.";
                case "ja" -> "共同制作 "+projectTitle+" / 精算 #"+settlement.getId()+": "+amount+"を振り込みました。";
                case "fil" -> "Proyekto "+projectTitle+" / Settlement #"+settlement.getId()+": Naipadala ang "+amount+".";
                default -> "공동제작 "+projectTitle+" / 정산 #"+settlement.getId()+": "+amount+" 입금을 완료했어요.";
            };
        }
        return new NotificationPublisher.Text(title,body);
    }
    private static CustomException conflict(boolean accountRequest){return new CustomException(accountRequest?NotificationErrorCode.CONFLICT:SettlementErrorCode.CONFLICT);}
    private record Locked(Member admin,Member owner,Settlement settlement){}
}
