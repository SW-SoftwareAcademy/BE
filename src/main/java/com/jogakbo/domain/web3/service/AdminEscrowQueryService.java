package com.jogakbo.domain.web3.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.web3.dto.OrderResponses;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.exception.Web3Exception;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.ArrayList;

@Service
@RequiredArgsConstructor
public class AdminEscrowQueryService {
    private final MemberAccess members;
    private final ParticipationRepository tickets;
    private final EscrowOrderGate gate;
    private final com.jogakbo.domain.web3.chain.EscrowRpc rpc;

    public OrderResponses.AdminOrder get(Long adminId, long participationId) {
        members.findAdmin(adminId);
        if (tickets.findMemberIdById(participationId).isEmpty()) throw new Web3Exception(Web3ErrorCode.NOT_FOUND);
        var order = gate.registered(participationId);
        var chain = gate.onChain(order);
        long now = gate.effectiveNow();
        var actions = new ArrayList<String>();
        if ("FUNDED".equals(chain.state()) && now <= chain.shipDeadline()) actions.add("SHIPMENT");
        if ("SHIPPED".equals(chain.state())) {
            if (chain.deliveredAt() == 0) actions.add("DELIVERY");
            // The contract checks block.timestamp, and the execution API uses the latest block time too.
            else if (chain.autoConfirmDue(rpc.latestTime().getEpochSecond())) actions.add("AUTO_CONFIRMATION");
        }
        if ("DISPUTED".equals(chain.state())) actions.add("RESOLUTION");
        return new OrderResponses.AdminOrder(participationId, order.getOrderId(), chain.state(),
                EscrowOrderRegistry.at(chain.shipDeadline()),
                chain.deliveredAt() == 0 ? null : EscrowOrderRegistry.at(chain.deliveredAt()),
                chain.deliveredAt() == 0 ? null : EscrowOrderRegistry.at(chain.autoConfirmAt()), actions);
    }
}
