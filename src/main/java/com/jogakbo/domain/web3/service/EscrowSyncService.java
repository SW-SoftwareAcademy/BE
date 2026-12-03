package com.jogakbo.domain.web3.service;

import com.jogakbo.domain.web3.chain.EscrowRpc;
import com.jogakbo.domain.web3.chain.Web3Settings;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.repository.EscrowOrderRepository;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;

@Service @RequiredArgsConstructor
public class EscrowSyncService {
    private final EscrowOrderRepository orders;
    private final EscrowRpc rpc;
    private final EscrowEventApplier applier;
    private final Web3Settings settings;

    /** 외부 RPC 호출은 DB 쓰기 트랜잭션 밖에서 끝낸다. 적용 시 커서가 바뀌었으면 재적용하지 않는다. */
    public boolean sync(long id) {
        var snapshot=orders.findById(id).orElseThrow(()->new CustomException(Web3ErrorCode.NOT_FOUND));
        if(!snapshot.getEscrowAddress().equals(settings.escrow()) || !snapshot.getUsdcAddress().equals(settings.usdc()))
            throw new CustomException(Web3ErrorCode.UNAVAILABLE);
        long head=rpc.confirmedHead();
        if(snapshot.getLastBlock()!=null && !rpc.block(snapshot.getLastBlock()).hash().equals(snapshot.getLastBlockHash()))
            throw new CustomException(Web3ErrorCode.UNAVAILABLE);
        long from=snapshot.getNextBlock();
        if(head<from) return true;
        // 체인에 아직 만들어지지 않은 주문은 이벤트가 있을 수 없으므로 긴 과거 구간을 한 번에 건너뛴다.
        if(head-from>=2000 && "NONE".equals(snapshot.getState()) && rpc.orderAt(snapshot.getOrderId(),head).absent()) {
            applier.apply(snapshot.getId(),snapshot.getProjectId(),from,head,rpc.block(head).hash(),List.of());
            return true;
        }
        long to=Math.min(head,Math.addExact(from,1999));
        var blockCache=new HashMap<Long,EscrowRpc.Block>();
        var batch=rpc.events(snapshot.getOrderId(),from,to).stream().map(event->{
            var block=blockCache.computeIfAbsent(event.blockNumber(),rpc::block);
            if(!block.hash().equals(event.blockHash())) throw new CustomException(Web3ErrorCode.UNAVAILABLE);
            return new EscrowEventApplier.Verified(event,LocalDateTime.ofInstant(block.time(),ZoneId.systemDefault()));
        }).toList();
        var last=rpc.block(to);
        // 조회 도중 말단 블록이 바뀌면 서로 다른 분기의 이벤트를 섞어 반영하지 않는다.
        if(blockCache.containsKey(to) && !blockCache.get(to).hash().equals(last.hash()))
            throw new CustomException(Web3ErrorCode.UNAVAILABLE);
        applier.apply(snapshot.getId(),snapshot.getProjectId(),from,to,last.hash(),batch);
        return to==head;
    }
}
