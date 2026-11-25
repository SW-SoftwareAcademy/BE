package com.jogakbo.domain.support.entity;
import com.jogakbo.global.common.BaseTimeEntity;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.LocalDateTime;
import java.util.Map;
@Entity @Getter @NoArgsConstructor(access=AccessLevel.PROTECTED)
@Table(name="support_inquiries",uniqueConstraints={@UniqueConstraint(name="uk_support_member_key",columnNames={"member_id","key_hash"}),@UniqueConstraint(name="uk_support_answer_key",columnNames={"answered_by","answer_key_hash"})},
        indexes={@Index(name="ix_support_status_time",columnList="status,created_at,id"),@Index(name="ix_support_member_time",columnList="member_id,created_at,id")})
public class SupportInquiry extends BaseTimeEntity {
    public enum Category{SHIPPING,SETTLEMENT,PAYMENT}
    public enum Status{WAITING,ANSWERED}
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(nullable=false) private Long memberId;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR) @Column(nullable=false,length=20) private Category category;
    @Column(nullable=false,length=100) private String title;
    @Column(nullable=false,length=2000) private String content;
    private Long projectId;
    @JdbcTypeCode(SqlTypes.CHAR) @Column(length=2) private String countryCode;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR) @Column(nullable=false,length=20) private Status status;
    private long version;
    @Column(length=5000) private String answerContent;
    private Long answeredBy;
    private LocalDateTime answeredAt;
    @Column(length=64) private String keyHash;
    @Column(nullable=false,length=64) private String fingerprint;
    @Column(length=64) private String answerKeyHash;
    @Column(length=64) private String answerFingerprint;
    @JdbcTypeCode(SqlTypes.JSON) private Map<String,Object> answerResponse;
    public SupportInquiry(Long member,Category category,String title,String content,Long project,String country,String key,String fp){
        memberId=member;this.category=category;this.title=title;this.content=content;projectId=project;countryCode=country;status=Status.WAITING;keyHash=key;fingerprint=fp;
    }
    public void answer(String content,Long admin,LocalDateTime now,String hash,String fp){status=Status.ANSWERED;answerContent=content;answeredBy=admin;answeredAt=now;answerKeyHash=hash;answerFingerprint=fp;version++;}
    public void response(Map<String,Object> response){answerResponse=response;}
}
