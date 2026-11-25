package com.jogakbo.domain.settlement.entity;
import com.jogakbo.global.common.BaseTimeEntity;
import jakarta.persistence.*;
import lombok.*;
@Entity @Getter @NoArgsConstructor(access=AccessLevel.PROTECTED)
@Table(name="artist_payout_accounts",uniqueConstraints=@UniqueConstraint(name="uk_payout_artist",columnNames="artist_id"))
public class ArtistPayoutAccount extends BaseTimeEntity {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(nullable=false) private Long artistId;
    @Column(nullable=false,length=30) private String bankName;
    @Column(nullable=false,length=128) private String accountNumberCiphertext;
    @Column(nullable=false,length=32) private String accountNumberIv;
    @Column(nullable=false,length=20) private String encryptionKeyId;
    @Column(nullable=false,length=4) private String accountLast4;
    @Column(nullable=false,length=30) private String holderName;
    private long version;
    public ArtistPayoutAccount(Long artistId) {this.artistId=artistId;}
    public void replace(String bank,String cipher,String iv,String keyId,String last4,String holder) {
        bankName=bank;accountNumberCiphertext=cipher;accountNumberIv=iv;encryptionKeyId=keyId;accountLast4=last4;holderName=holder;version++;
    }
    public String masked() {return "****"+accountLast4;}
}
