package com.jogakbo.domain.settlement.service;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.project.service.ProjectStudioAccess;
import com.jogakbo.domain.settlement.dto.request.PayoutAccountRequest;
import com.jogakbo.domain.settlement.entity.ArtistPayoutAccount;
import com.jogakbo.domain.settlement.exception.SettlementErrorCode;
import com.jogakbo.global.exception.*;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.LocalDateTime;

@Service @RequiredArgsConstructor
public class PayoutAccountService {
    private final ProjectStudioAccess access;
    private final ArtistRepository artists;
    private final PayoutAccountCipher cipher;
    private final EntityManager em;

    @Transactional(readOnly=true)
    public Destination get(Long memberId) {
        var artist=access.artist(memberId,false);var account=find(artist.getId());
        return new Destination(summary(account),null,"INTEGRATION_PENDING",account==null?0:account.getVersion(),false);
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public BankAccount save(Long memberId,PayoutAccountRequest input) {
        var artist=access.artist(memberId,true);
        artists.findLockedByMemberId(memberId).orElseThrow();
        var account=find(artist.getId());
        if((account==null?0:account.getVersion())!=input.expectedVersion())throw new CustomException(SettlementErrorCode.ACCOUNT_CONFLICT);
        String number=input.accountNumber().replaceAll("[\\s-]","");
        if(!number.matches("[0-9]{8,20}"))throw new InvalidInputException("accountNumber: 숫자 8~20자리를 입력해 주세요.");
        var encrypted=cipher.encrypt(artist.getId(),number);
        boolean fresh=account==null;
        if(fresh)account=new ArtistPayoutAccount(artist.getId());
        account.replace(input.bankName().strip(),encrypted.ciphertext(),encrypted.iv(),encrypted.keyId(),number.substring(number.length()-4),input.holderName().strip());
        if(fresh)em.persist(account);
        em.flush();return summary(account);
    }
    public ArtistPayoutAccount find(Long artistId) {
        return em.createQuery("select a from ArtistPayoutAccount a where a.artistId=:id",ArtistPayoutAccount.class).setParameter("id",artistId).getResultStream().findFirst().orElse(null);
    }
    public static BankAccount summary(ArtistPayoutAccount a){return a==null?null:new BankAccount(a.getBankName(),a.masked(),a.getHolderName(),a.getVersion(),false,a.getCreatedAt());}
    @io.swagger.v3.oas.annotations.media.Schema(name="PayoutBankAccount")
    public record BankAccount(String bankName,String accountNumberMasked,String holderName,long version,boolean holderNameVerified,LocalDateTime registeredAt){}
    @io.swagger.v3.oas.annotations.media.Schema(name="PayoutAccountDestination")
    public record Destination(BankAccount bankAccount,Object wallet,String walletStatus,long version,boolean holderNameVerified){}
}
