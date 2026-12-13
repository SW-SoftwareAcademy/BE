package com.jogakbo.domain.settlement.service;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.project.entity.*;
import com.jogakbo.domain.project.service.ProjectStudioAccess;
import com.jogakbo.domain.settlement.dto.ArtistSettlementResponses;
import com.jogakbo.domain.settlement.entity.*;
import com.jogakbo.domain.settlement.exception.SettlementErrorCode;
import com.jogakbo.global.common.PageInfo;
import com.jogakbo.global.exception.*;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class SettlementQueryService {
    private final MemberAccess members;
    private final ProjectStudioAccess access;
    private final PayoutAccountService accounts;
    private final EntityManager em;

    public ArtistSettlementResponses.Page mine(Long memberId,String month,int page,int size){
        var artist=access.artist(memberId,false);YearMonth selected;
        try{selected=month==null?YearMonth.now(ZoneId.of("Asia/Seoul")):YearMonth.parse(month);}catch(RuntimeException ex){throw new InvalidInputException("month: YYYY-MM 형식이 필요합니다.");}
        String base=" from Project p where p.artist.id=:id and (p.status in :states or exists(select s.id from Settlement s where s.projectId=p.id))";
        var states=List.of(ProjectStatus.RECRUITING,ProjectStatus.PAYMENT,ProjectStatus.PRODUCTION,ProjectStatus.SHIPPED);
        var projects=em.createQuery("select p"+base+" order by p.createdAt desc,p.id desc",Project.class)
                .setParameter("id",artist.getId()).setParameter("states",states).setFirstResult(Math.toIntExact((long)page*size)).setMaxResults(size).getResultList();
        long total=em.createQuery("select count(p)"+base,Long.class).setParameter("id",artist.getId()).setParameter("states",states).getSingleResult();
        List<ArtistSettlementResponses.Row> rows=new ArrayList<>();
        for(var p:projects){var s=findByProject(p.getId());rows.add(new ArtistSettlementResponses.Row(p.getId(),s==null?null:s.getId(),p.getTitle(),
                s==null?"NOT_SETTLED":s.getStatus().name(),s==null?null:s.getCardNet(),p.getDepartedAt(),
                s==null?null:s.getCardPaidAt(),p.getImageUrls().isEmpty()?null:p.getImageUrls().getFirst(),s==null?null:s.getPaidQuantity(),
                p.getStatus(),projectDisplayState(p)));}
        var all=em.createQuery("select s from Settlement s where s.artistId=:id",Settlement.class).setParameter("id",artist.getId()).getResultList();
        long waiting=all.stream().filter(s->s.getStatus()!=Settlement.Status.COMPLETED).mapToLong(Settlement::getCardNet).sum();
        long completed=all.stream().filter(s->s.getCompletedAt()!=null && YearMonth.from(s.getCompletedAt()).equals(selected)).mapToLong(Settlement::getCardNet).sum();
        var account=accounts.find(artist.getId());
        return new ArtistSettlementResponses.Page(rows,page(page,size,total),new ArtistSettlementResponses.Summary(waiting,completed,selected.toString(),waiting,completed),
                new ArtistSettlementResponses.PayoutDestination(account==null?null:account.getBankName()+" "+account.masked(),null,"INTEGRATION_PENDING"));
    }
    public ArtistSettlementResponses.Detail artistDetail(Long memberId,Long id){
        var artist=access.artist(memberId,false);var s=find(id);
        if(!artist.getId().equals(s.getArtistId()))throw new CustomException(SettlementErrorCode.NOT_FOUND);
        var p=em.find(Project.class,s.getProjectId());var account=accounts.find(s.getArtistId());
        var bank=s.getCardPaidAt()!=null
                ?new ArtistSettlementResponses.BankAccount(s.getPayoutBankName(),s.getPayoutAccountMasked(),s.getPayoutHolderName(),s.getPayoutAccountVersion(),null,null)
                :account==null?null:new ArtistSettlementResponses.BankAccount(account.getBankName(),account.masked(),account.getHolderName(),account.getVersion(),false,account.getCreatedAt());
        return new ArtistSettlementResponses.Detail(s.getId(),p.getId(),p.getTitle(),s.getStatus(),s.getVersion(),
                Math.addExact(s.getCardGross(),s.getUsdcGross()),s.getFeeRate(),Math.addExact(s.getCardFee(),s.getUsdcFee()),s.getCardNet(),
                new ArtistSettlementResponses.Card(s.getCardGross(),s.getCardFee(),s.getCardNet(),s.getCardPaidAt(),s.getCardPaymentCount(),s.getCardQuantity()),
                new ArtistSettlementResponses.Usdc(s.getUsdcGross(),s.getUsdcFee(),s.getUsdcNet(),s.getUsdcPayoutAmount(),s.getUsdcPayoutStatus(),s.getUsdcPayoutStatus(),
                        s.getUsdcPaidAt(),s.getUsdcTxHash(),s.getUsdcPaymentCount(),s.getUsdcQuantity()),
                bank,s.getDueAt(),due(s),s.getHeldAt()==null?null:new ArtistSettlementResponses.Hold(s.getHoldReason(),s.getHeldAt()),
                s.getPaidQuantity(),s.getUnitPriceSnapshot(),s.getDepartedAt(),s.getAllCountriesShippedAt());
    }
    public Map<String,Object> adminDetail(Long memberId,Long id){members.findAdmin(memberId);return detail(find(id),true);}

    public Map<String,Object> adminList(Long adminId,String status,String keyword,int page,int size){
        members.findAdmin(adminId);Settlement.Status chosen;
        try{chosen=Settlement.Status.valueOf(status);}catch(RuntimeException e){throw new InvalidInputException("status: WAITING/ON_HOLD/COMPLETED 중 선택해 주세요.");}
        String term=keyword==null?"":keyword.strip().toLowerCase(Locale.ROOT);
        List<Settlement.Status> states=chosen==Settlement.Status.WAITING?List.of(Settlement.Status.WAITING,Settlement.Status.ON_HOLD):List.of(chosen);
        String base=" from Settlement s, Project p where p.id=s.projectId and s.status in :states and (:term='' or locate(:term,lower(p.title))>0 or locate(:term,lower(p.artist.artistName))>0)";
        var settlements=em.createQuery("select s"+base+" order by s.dueAt,s.id",Settlement.class).setParameter("states",states).setParameter("term",term)
                .setFirstResult(Math.toIntExact((long)page*size)).setMaxResults(size).getResultList();
        long total=em.createQuery("select count(s)"+base,Long.class).setParameter("states",states).setParameter("term",term).getSingleResult();
        var content=settlements.stream().map(s->{var p=em.find(Project.class,s.getProjectId());boolean registered=accounts.find(s.getArtistId())!=null;
            return map("settlementId",s.getId(),"projectId",s.getProjectId(),"artistName",p.getArtist().getArtistName(),"title",p.getTitle(),"status",s.getStatus(),
                    "bankPayoutAmount",s.getCardNet(),"dueAt",s.getDueAt(),"dueState",due(s),"accountMissing",!registered,"payoutAccountRegistered",registered,"allCountriesShippedAt",s.getAllCountriesShippedAt(),"thumbnailUrl",p.getImageUrls().isEmpty()?null:p.getImageUrls().getFirst(),"accountRequestedAt",s.getAccountRequestedAt(),"accountRegisteredAt",registered?accounts.find(s.getArtistId()).getCreatedAt():null);}).toList();
        long waiting=em.createQuery("select count(s) from Settlement s where s.status<>:done",Long.class).setParameter("done",Settlement.Status.COMPLETED).getSingleResult();
        long completed=em.createQuery("select count(s) from Settlement s where s.status=:done",Long.class).setParameter("done",Settlement.Status.COMPLETED).getSingleResult();
        return map("content",content,"pageInfo",page(page,size,total),"counts",Map.of("WAITING",waiting,"COMPLETED",completed,"ON_HOLD",em.createQuery("select count(s) from Settlement s where s.status=:state",Long.class).setParameter("state",Settlement.Status.ON_HOLD).getSingleResult()));
    }
    private Map<String,Object> detail(Settlement s,boolean admin){
        var p=em.find(Project.class,s.getProjectId());var account=accounts.find(s.getArtistId());
        Object bank=s.getCardPaidAt()!=null?map("bankName",s.getPayoutBankName(),"accountNumberMasked",s.getPayoutAccountMasked(),"holderName",s.getPayoutHolderName(),"version",s.getPayoutAccountVersion()):PayoutAccountService.summary(account);
        var result=map("settlementId",s.getId(),"projectId",p.getId(),"projectTitle",p.getTitle(),"status",s.getStatus(),"version",s.getVersion(),
                "grossAmount",Math.addExact(s.getCardGross(),s.getUsdcGross()),"feeRate",s.getFeeRate(),"feeAmount",Math.addExact(s.getCardFee(),s.getUsdcFee()),"netAmount",s.getCardNet(),
                "card",map("grossAmount",s.getCardGross(),"feeAmount",s.getCardFee(),"netAmount",s.getCardNet(),"paidAt",s.getCardPaidAt(),"paymentCount",s.getCardPaymentCount(),"quantity",s.getCardQuantity()),
                "usdc",map("grossAmount",s.getUsdcGross(),"feeAmount",s.getUsdcFee(),"netAmount",s.getUsdcNet(),"payoutAmountUsdc",s.getUsdcPayoutAmount(),"payoutStatus",s.getUsdcPayoutStatus(),"status",s.getUsdcPayoutStatus(),"paidAt",s.getUsdcPaidAt(),"txHash",s.getUsdcTxHash(),"paymentCount",s.getUsdcPaymentCount(),"quantity",s.getUsdcQuantity()),
                "bankAccount",bank,"dueAt",s.getDueAt(),"dueState",due(s),"hold",s.getHeldAt()==null?null:map("reason",s.getHoldReason(),"heldAt",s.getHeldAt()),
                "paidQuantity",s.getPaidQuantity(),"unitPrice",s.getUnitPriceSnapshot(),"departedAt",s.getDepartedAt(),"allCountriesShippedAt",s.getAllCountriesShippedAt());
        if(admin){
            result.put("thumbnailUrl",p.getImageUrls().isEmpty()?null:p.getImageUrls().getFirst());
            result.put("accountRequestedAt",s.getAccountRequestedAt());
            LocalDateTime nextAccountRequest=s.getAccountRequestedAt()==null?null:s.getAccountRequestedAt().plusHours(24);
            result.put("nextAccountRequestAvailableAt",nextAccountRequest);
            result.put("accountRegisteredAt",account==null?null:account.getCreatedAt());
            var heldBy=s.getHeldBy()==null?null:em.find(com.jogakbo.domain.member.entity.Member.class,s.getHeldBy());
            if(s.getHeldAt()!=null)result.put("hold",map("reason",s.getHoldReason(),"heldAt",s.getHeldAt(),"heldBy",s.getHeldBy(),"heldByName",heldBy==null?null:heldBy.getNickname()));
            var actions=new ArrayList<String>();
            if(s.getStatus()==Settlement.Status.ON_HOLD)actions.add("RELEASE_HOLD");
            if(s.getStatus()!=Settlement.Status.COMPLETED && s.getCardNet()>0){
                if(s.getStatus()==Settlement.Status.WAITING)actions.add("HOLD");
                if(account!=null)actions.add("CONFIRM_BANK_PAYOUT");
                else if(nextAccountRequest==null || !LocalDateTime.now().isBefore(nextAccountRequest))actions.add("REQUEST_PAYOUT_ACCOUNT");
            }
            Object payoutAccount=bank==null?null:map("bankName",s.getStatus()==Settlement.Status.COMPLETED?s.getPayoutBankName():account.getBankName(),
                    "accountNumberMasked",s.getStatus()==Settlement.Status.COMPLETED?s.getPayoutAccountMasked():account.masked(),
                    "holderName",s.getStatus()==Settlement.Status.COMPLETED?s.getPayoutHolderName():account.getHolderName(),
                    "accountAccessRequired",true,"holderNameVerified",false);
            var shipments=em.createQuery("select c from ProjectCountry c where c.projectId=:id and c.shippedAt is not null order by c.countryCode",ProjectCountry.class).setParameter("id",p.getId()).getResultStream()
                    .map(c->map("countryCode",c.getCountryCode(),"shippedAt",c.getShippedAt())).toList();
            result.putAll(map("artist",map("artistId",s.getArtistId(),"name",p.getArtist().getArtistName(),"verifiedLegalName",null),"payoutAccount",payoutAccount,"shipments",shipments,"ledgerReconciled",null,"allowedActions",actions,
                    "successfulPayoutCount",em.createQuery("select count(x) from Settlement x where x.artistId=:id and x.status=:done",Long.class).setParameter("id",s.getArtistId()).setParameter("done",Settlement.Status.COMPLETED).getSingleResult()));
        }
        return result;
    }
    private static String projectDisplayState(Project p) {
        return switch (p.getStatus()) {
            case PAYMENT -> p.getPaymentCompletedAt()==null?"PAYMENT":"PAYMENT_COMPLETE";
            case PRODUCTION -> p.getProductionCompletedAt()==null?"PRODUCTION":"PRODUCTION_COMPLETE";
            default -> p.getStatus().name();
        };
    }
    public Settlement find(Long id){var s=em.find(Settlement.class,id);if(s==null)throw new CustomException(SettlementErrorCode.NOT_FOUND);return s;}
    private Settlement findByProject(Long id){return em.createQuery("select s from Settlement s where s.projectId=:id",Settlement.class).setParameter("id",id).getResultStream().findFirst().orElse(null);}
    private static PageInfo page(int p,int s,long total){return new PageInfo(p,s,total,(int)Math.ceilDiv(total,s));}
    public static String due(Settlement s){if(s.getStatus()!=Settlement.Status.WAITING)return null;long days=ChronoUnit.DAYS.between(LocalDate.now(ZoneId.of("Asia/Seoul")),s.getDueAt().toLocalDate());return days<0?"OVERDUE":days==0?"DUE_TODAY":"D_"+days;}
    static Map<String,Object> map(Object... pairs){var m=new LinkedHashMap<String,Object>();for(int i=0;i<pairs.length;i+=2)m.put((String)pairs[i],pairs[i+1]);return m;}
}
