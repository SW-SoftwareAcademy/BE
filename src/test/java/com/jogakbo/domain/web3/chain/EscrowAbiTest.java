package com.jogakbo.domain.web3.chain;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import java.math.BigInteger;
import static org.assertj.core.api.Assertions.*;

class EscrowAbiTest {
    ObjectMapper json = new ObjectMapper();
    ObjectNode deposited() {
        var log = json.createObjectNode();
        log.put("address", "0x82D2cef40268616DF9afFbDc9424B61a10e3678d");
        log.putArray("topics").add(EscrowAbi.hash("Deposited(bytes32,address,uint256)"))
                .add(EscrowAbi.orderId(9100)).add("0x" + "0".repeat(24) + "1".repeat(40));
        log.put("data", "0x" + "%064x".formatted(BigInteger.valueOf(1000000)));
        log.put("removed", false);log.put("transactionHash", "0x" + "a".repeat(64));
        log.put("blockHash", "0x" + "b".repeat(64));log.put("blockNumber", "0x10");log.put("logIndex", "0x0");
        return log;
    }
    @Test void ethereumKeccakVectorIsNotSha3() {
        assertThat(EscrowAbi.hash("")).isEqualTo("0xc5d2460186f7233c927e7db2dcc703c0e500b653ca82273b7bfad8045d85a470");
        assertThat(EscrowAbi.hash("Transfer(address,address,uint256)"))
                .isEqualTo("0xddf252ad1be2c89b69c2b068fc378daa952ba7f163c4a11628f55a4df523b3ef");
    }
    @Test void decodesIndexedFieldsAndExactIntegerAmount() {
        var event = EscrowAbi.decode(deposited());
        assertThat(event.kind()).isEqualTo(EscrowAbi.Kind.DEPOSITED);
        assertThat(event.amount()).isEqualTo(BigInteger.valueOf(1000000));
        assertThat(event.actor()).isEqualTo("0x" + "1".repeat(40));
        assertThat(event.blockNumber()).isEqualTo(16);
        assertThat(event.orderId()).isNotEqualTo(EscrowAbi.orderId(9101));
    }
    @Test void rejectsRemovedMalformedAndWrongWidthData() {
        var log = deposited();log.put("removed", true);
        assertThatThrownBy(() -> EscrowAbi.decode(log)).isInstanceOf(IllegalArgumentException.class);
        log.put("removed", false);log.put("data", "0x1");
        assertThatThrownBy(() -> EscrowAbi.decode(log)).isInstanceOf(IllegalArgumentException.class);
        log.put("data", "0x" + "0".repeat(64));
        assertThatThrownBy(() -> EscrowAbi.decode(log)).isInstanceOf(IllegalArgumentException.class);
    }
}
