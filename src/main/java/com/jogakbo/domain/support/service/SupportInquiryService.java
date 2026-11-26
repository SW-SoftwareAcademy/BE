package com.jogakbo.domain.support.service;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.common.entity.OperationAuditLog;
import com.jogakbo.domain.member.entity.*;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.service.*;
import com.jogakbo.domain.participation.entity.*;
import com.jogakbo.domain.project.entity.*;
import com.jogakbo.domain.support.dto.request.SupportInquiryRequests.*;
import com.jogakbo.domain.support.entity.SupportInquiry;
import com.jogakbo.domain.support.exception.SupportErrorCode;
import com.jogakbo.global.common.*;
import com.jogakbo.global.exception.*;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.LocalDateTime;
import java.util.*;

@Service @RequiredArgsConstructor
public class SupportInquiryService {
    private final MemberAccess access;
    private final MemberRepository members;
    private final ArtistRepository artists;
    private final NotificationPublisher notifications;
    private final OperationEmailService emails;
    private final ObjectMapper json;
    private final EntityManager em;

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> create(Long memberId,String key,Create input){
        var member=access.lockUser(memberId);String hash=IdempotencyKeys.hashKey(key);
        String fp=IdempotencyKeys.fingerprint(json,input.category(),input.title().strip(),input.content().strip(),input.projectId()==null?"":input.projectId());
        if(hash!=null){var old=em.createQuery("select i from SupportInquiry i where i.memberId=:id and i.keyHash=:key",SupportInquiry.class).setParameter("id",memberId).setParameter("key",hash).getResultStream().findFirst();
            if(old.isPresent()){if(!old.get().getFingerprint().equals(fp))throw conflict();return created(old.get());}}
        var artist=artists.findByMemberId(memberId).orElse(null);
        if(input.category()==SupportInquiry.Category.SETTLEMENT && artist==null)throw new InvalidInputException("category: 정산 문의는 작가만 보낼 수 있습니다.");
        String country=member.getCountryCode();
        if(input.projectId()!=null){
            var p=em.find(Project.class,input.projectId());if(p==null)throw missing();
            var tickets=em.createQuery("select t from Participation t where t.memberId=:member and t.project.id=:p and t.status<>:cancelled order by t.id desc",Participation.class)
                    .setParameter("member",memberId).setParameter("p",p.getId()).setParameter("cancelled",ParticipationStatus.CANCELLED).setMaxResults(1).getResultList();
            if(tickets.isEmpty()&&(artist==null||!p.getArtist().getId().equals(artist.getId())))throw missing();
            if(!tickets.isEmpty())country=tickets.getFirst().getCountryCode();
        }
        if(em.createQuery("select count(i) from SupportInquiry i where i.memberId=:id and i.status=:state",Long.class).setParameter("id",memberId).setParameter("state",SupportInquiry.Status.WAITING).getSingleResult()>=5)throw new CustomException(SupportErrorCode.LIMIT);
        var inquiry=new SupportInquiry(memberId,input.category(),input.title().strip(),input.content().strip(),input.projectId(),country,hash,fp);
        em.persist(inquiry);em.flush();return created(inquiry);
    }
    @Transactional(readOnly=true)
    public Map<String,Object> list(Long memberId,boolean admin,String state,String keyword,int page,int size){
        if(admin)access.findAdmin(memberId);else access.findUser(memberId);
        if(!List.of("ALL","WAITING","ANSWERED").contains(state)||admin&&state.equals("ALL"))throw new InvalidInputException("status: 허용된 문의 상태를 선택해 주세요.");
        String term=keyword==null?"":keyword.strip().toLowerCase(Locale.ROOT);
        String base=" from SupportInquiry i, Member m where m.id=i.memberId"+(admin?"":" and i.memberId=:member")
                +(state.equals("ALL")?"":" and i.status=:state")+" and (:term='' or locate(:term,lower(m.nickname))>0 or locate(:term,lower(i.title))>0 or locate(:term,lower(i.content))>0)";
        String order=admin&&state.equals("WAITING")?" order by i.createdAt,i.id":" order by i.createdAt desc,i.id desc";
        var q=em.createQuery("select i"+base+order,SupportInquiry.class);var count=em.createQuery("select count(i)"+base,Long.class);
        for(var query:List.of(q,count)){query.setParameter("term",term);if(!admin)query.setParameter("member",memberId);if(!state.equals("ALL"))query.setParameter("state",SupportInquiry.Status.valueOf(state));}
        long total=count.getSingleResult();var content=q.setFirstResult(Math.toIntExact((long)page*size)).setMaxResults(size).getResultStream().map(i->{
            var row=map("inquiryId",i.getId(),"title",i.getTitle(),"category",i.getCategory(),"status",i.getStatus(),"createdAt",i.getCreatedAt(),"answeredAt",i.getAnsweredAt());
            var project=i.getProjectId()==null?null:em.find(Project.class,i.getProjectId());
            if(admin){var member=em.find(Member.class,i.getMemberId());row.putAll(map("memberNickname",member.getNickname(),"memberType",memberType(member),"projectTitle",project==null?null:project.getTitle(),"projectId",i.getProjectId(),"memberId",i.getMemberId()));}
            else row.put("project",project==null?null:map("projectId",project.getId(),"title",project.getTitle()));
            return row;}).toList();
        String countBase="select count(i) from SupportInquiry i where i.status=:state"+(admin?"":" and i.memberId=:member");
        Map<String,Object> counts=new LinkedHashMap<>();long all=0;
        for(var status:SupportInquiry.Status.values()){var c=em.createQuery(countBase,Long.class).setParameter("state",status);if(!admin)c.setParameter("member",memberId);long n=c.getSingleResult();counts.put(status.name(),n);all+=n;}
        if(!admin)counts.put("ALL",all);
        return map("content",content,"pageInfo",new PageInfo(page,size,total,(int)Math.ceilDiv(total,size)),"counts",counts);
    }
    @Transactional(readOnly=true)
    public Map<String,Object> detail(Long memberId,Long id,boolean admin){
        if(admin)access.findAdmin(memberId);else access.findUser(memberId);
        var i=find(id);if(!admin&&!i.getMemberId().equals(memberId))throw missing();
        var project=i.getProjectId()==null?null:em.find(Project.class,i.getProjectId());
        var answer=i.getAnsweredAt()==null?null:map("content",i.getAnswerContent(),"answeredBy","JOGAKBO 고객센터","answeredAt",i.getAnsweredAt());
        var result=map("inquiryId",id,"category",i.getCategory(),"title",i.getTitle(),"content",i.getContent(),"status",i.getStatus(),"createdAt",i.getCreatedAt(),"answer",answer);
        if(!admin){result.put("project",project==null?null:map("projectId",project.getId(),"title",project.getTitle(),"status",project.getStatus()));return result;}
        var member=em.find(Member.class,i.getMemberId());LocalDateTime shipped=null,lastNotice=null;
        if(project!=null){
            var country=em.createQuery("select c from ProjectCountry c where c.projectId=:id and c.countryCode=:code",ProjectCountry.class)
                    .setParameter("id",project.getId()).setParameter("code",i.getCountryCode()).getResultStream().findFirst().orElse(null);
            shipped=country==null?null:country.getShippedAt();
            lastNotice=em.createQuery("select max(n.sentAt) from ArtistOperationNotice n where n.projectId=:id",LocalDateTime.class).setParameter("id",project.getId()).getSingleResult();
        }
        String template=switch(i.getCategory()){case SHIPPING->shipped==null?"SHIPPING_DELAY":"SHIPPING";case SETTLEMENT->"SETTLEMENT";case PAYMENT->"PAYMENT";};
        String draft=switch(i.getCategory()){case SHIPPING->"배송 상태를 확인하고 안내드릴게요.";case SETTLEMENT->"정산 내역을 확인하고 안내드릴게요.";case PAYMENT->"결제 내역을 확인하고 안내드릴게요.";};
        result.putAll(map("version",i.getVersion(),"member",map("memberId",member.getId(),"nickname",member.getNickname(),"memberType",memberType(member)),"projectId",i.getProjectId(),
                "context",map("projectStatus",project==null?null:project.getStatus(),"countryCode",i.getCountryCode(),"shipmentStatus",project==null?null:shipped==null?"PENDING":"SHIPPED","lastAdminNotificationAt",lastNotice),
                "replyTemplate",map("type",template,"content",draft),"projectTitle",project==null?null:project.getTitle()));
        return result;
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> answer(Long adminId,Long id,String key,Answer input){
        var admin=access.lockAdmin(adminId);var i=find(id);
        var member=members.findLockedById(i.getMemberId()).orElseThrow();
        if(i.getProjectId()!=null){var p=em.find(Project.class,i.getProjectId());if(p!=null){em.lock(p.getArtist(),LockModeType.PESSIMISTIC_WRITE);em.lock(p,LockModeType.PESSIMISTIC_WRITE);}}
        em.refresh(i,LockModeType.PESSIMISTIC_WRITE);
        String hash=IdempotencyKeys.hashKey(key),fp=IdempotencyKeys.fingerprint(json,id,input.content().strip(),input.expectedVersion());
        if(hash!=null){var old=em.createQuery("select i from SupportInquiry i where i.answeredBy=:admin and i.answerKeyHash=:key",SupportInquiry.class).setParameter("admin",adminId).setParameter("key",hash).getResultStream().findFirst();
            if(old.isPresent()){if(!fp.equals(old.get().getAnswerFingerprint()))throw conflict();return old.get().getAnswerResponse();}}
        if(i.getStatus()!=SupportInquiry.Status.WAITING || i.getVersion()!=input.expectedVersion())throw conflict();
        var now=LocalDateTime.now();i.answer(input.content().strip(),adminId,now,hash,fp);
        String title=answerTitle(member.getPreferredLanguage());String preview=i.getAnswerContent().substring(0,Math.min(500,i.getAnswerContent().length()));Long notice=null;
        if(member.getStatus()==MemberStatus.ACTIVE && member.getRole()==MemberRole.USER)notice=notifications.publish(member.getId(),new NotificationPublisher.Notice(Notification.Type.SUPPORT_ANSWER,Notification.TargetType.SUPPORT_INQUIRY,id,NotificationPublisher.PushPreference.GENERAL,null),lang->new NotificationPublisher.Text(answerTitle(lang),preview));
        var email=emails.queue(member.getId(),"SUPPORT_ANSWER",id,title,i.getAnswerContent());
        var delivery=map("inApp",notice==null?"SKIPPED":"STORED","email",email.getStatus().name());
        var audit=OperationAuditLog.operation("SUPPORT","SUPPORT_ANSWERED","SUPPORT_INQUIRY",id,i.getTitle(),adminId,admin.getNickname(),"고객 문의 답변",null,
                map("status","WAITING"),map("status","ANSWERED","version",i.getVersion()),map("notificationId",notice,"emailId",email.getId()),null);em.persist(audit);
        var result=map("inquiryId",id,"status",i.getStatus(),"answeredAt",now,"delivery",delivery,"version",i.getVersion());
        @SuppressWarnings("unchecked") Map<String,Object> persisted=json.convertValue(result,Map.class);i.response(persisted);return result;
    }
    private String memberType(Member member){return artists.findByMemberId(member.getId()).isPresent()?"ARTIST":member.getMemberType().name();}
    private static String answerTitle(String language){return switch(language){case "en"->"Support has answered your inquiry";case "ja"->"お問い合わせに回答しました";case "fil"->"Nasagot na ang iyong tanong";default->"고객센터 답변이 도착했어요";};}
    private SupportInquiry find(Long id){var i=em.find(SupportInquiry.class,id);if(i==null)throw missing();return i;}
    private static Map<String,Object> created(SupportInquiry i){return map("inquiryId",i.getId(),"category",i.getCategory(),"title",i.getTitle(),"projectId",i.getProjectId(),"status",SupportInquiry.Status.WAITING,"createdAt",i.getCreatedAt());}
    private static CustomException missing(){return new CustomException(SupportErrorCode.NOT_FOUND);}
    private static CustomException conflict(){return new CustomException(SupportErrorCode.CONFLICT);}
    private static Map<String,Object> map(Object... pairs){var m=new LinkedHashMap<String,Object>();for(int i=0;i<pairs.length;i+=2)m.put((String)pairs[i],pairs[i+1]);return m;}
}
