package com.jogakbo.domain.web3.service;

import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.exception.Web3Exception;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** 별도 컨테이너의 Web3 서버만 부르는 내부 API 의 공유 비밀 확인. 비밀을 설정하지 않으면 모두 거절한다. */
@Component
public class Web3InternalAccess {
    private static final int MINIMUM_LENGTH = 32;
    private final byte[] secret;

    public Web3InternalAccess(@Value("${WEB3_INTERNAL_SECRET:}") String secret) {
        this.secret = secret.strip().getBytes(StandardCharsets.UTF_8);
    }

    public void require(String presented) {
        if (secret.length < MINIMUM_LENGTH) {
            throw new Web3Exception(Web3ErrorCode.UNAVAILABLE, "Web3 내부 연동이 설정되지 않았어요.");
        }
        if (presented == null || !MessageDigest.isEqual(secret, presented.getBytes(StandardCharsets.UTF_8))) {
            throw new Web3Exception(Web3ErrorCode.FORBIDDEN, "Web3 서버만 호출할 수 있어요.");
        }
    }
}
