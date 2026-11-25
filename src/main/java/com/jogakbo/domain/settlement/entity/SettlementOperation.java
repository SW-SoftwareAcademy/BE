package com.jogakbo.domain.settlement.entity;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.LocalDateTime;
import java.util.Map;
@Entity @Getter @NoArgsConstructor(access=AccessLevel.PROTECTED)
@Table(name="settlement_operations",uniqueConstraints=@UniqueConstraint(name="uk_settlement_operation_key",columnNames={"actor_id","key_hash"}))
public class SettlementOperation {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(nullable=false) private Long settlementId;
    @Column(nullable=false) private Long actorId;
    @Column(nullable=false,length=30) private String action;
    @Column(length=64) private String keyHash;
    @Column(nullable=false,length=64) private String fingerprint;
    @JdbcTypeCode(SqlTypes.JSON) @Column(nullable=false) private Map<String,Object> response;
    @Column(nullable=false) private LocalDateTime createdAt;
    public SettlementOperation(Long settlement,Long actor,String action,String key,String fingerprint,Map<String,Object> result,LocalDateTime now){
        settlementId=settlement;actorId=actor;this.action=action;keyHash=key;this.fingerprint=fingerprint;response=result;createdAt=now;
    }
}
