package com.jogakbo.domain.settlement.service;
import com.jogakbo.domain.settlement.exception.SettlementErrorCode;
import com.jogakbo.global.exception.CustomException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import lombok.extern.slf4j.Slf4j;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Base64;

@Component @Slf4j
public class PayoutAccountCipher {
    private final byte[] key;
    private final String keyId;
    private final SecureRandom random = new SecureRandom();
    public PayoutAccountCipher(@Value("${app.payout-account.encryption-key:${PAYOUT_ACCOUNT_ENCRYPTION_KEY:}}") String value,
                               @Value("${app.payout-account.key-id:v1}") String keyId) {
        byte[] decoded=null;
        try {decoded=Base64.getDecoder().decode(value);}catch(IllegalArgumentException ignored){}
        this.key=decoded!=null && decoded.length==32 ? decoded : null;
        this.keyId=keyId;
        if(key==null || keyId.isBlank() || keyId.length()>20) log.warn("정산 계좌 암호화 설정이 없어 계좌 저장을 사용할 수 없습니다.");
    }
    public Encrypted encrypt(Long artistId,String account) {
        requireKey();
        byte[] iv=new byte[12];random.nextBytes(iv);
        try {
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,iv));
            cipher.updateAAD(aad(artistId));
            return new Encrypted(Base64.getEncoder().encodeToString(cipher.doFinal(account.getBytes(StandardCharsets.UTF_8))),Base64.getEncoder().encodeToString(iv),keyId);
        }catch(GeneralSecurityException exception){throw unavailable();}
    }
    // Internal validation/key rotation support only; no controller returns this value.
    String decrypt(Long artistId,Encrypted value) {
        requireKey();if(!keyId.equals(value.keyId()))throw unavailable();
        try {
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,Base64.getDecoder().decode(value.iv())));
            cipher.updateAAD(aad(artistId));
            return new String(cipher.doFinal(Base64.getDecoder().decode(value.ciphertext())),StandardCharsets.UTF_8);
        }catch(GeneralSecurityException|IllegalArgumentException exception){throw unavailable();}
    }
    private void requireKey(){if(key==null||keyId.isBlank()||keyId.length()>20)throw unavailable();}
    private static byte[] aad(Long id){return ("artist:"+id).getBytes(StandardCharsets.UTF_8);}
    private static CustomException unavailable(){return new CustomException(SettlementErrorCode.ENCRYPTION_UNAVAILABLE);}
    public record Encrypted(String ciphertext,String iv,String keyId){}
}
