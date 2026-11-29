package com.jogakbo.domain.web3.entity;

import com.jogakbo.domain.web3.chain.EscrowAbi;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Entity @Getter @NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "web3_escrow_events", uniqueConstraints = @UniqueConstraint(name = "uk_web3_event", columnNames = {"tx_hash", "log_index"}),
        indexes = @Index(name = "idx_web3_events_order", columnList = "order_id,block_number,log_index"))
public class EscrowEventLog {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false, length = 66) private String orderId;
    @Column(nullable = false, length = 66) private String txHash;
    @Column(nullable = false) private long logIndex;
    @Column(nullable = false) private long blockNumber;
    @Column(nullable = false, length = 66) private String blockHash;
    @Column(nullable = false, length = 20) private String kind;
    @Column(length = 78) private String amountUnits;
    @Column(nullable = false) private LocalDateTime confirmedAt;
    public EscrowEventLog(EscrowAbi.Event event, LocalDateTime at) {
        orderId=event.orderId();txHash=event.txHash();logIndex=event.logIndex();blockNumber=event.blockNumber();
        blockHash=event.blockHash();kind=event.kind().name();amountUnits=event.amount()==null?null:event.amount().toString();confirmedAt=at;
    }
}
