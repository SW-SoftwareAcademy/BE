package com.jogakbo.domain.web3.controller;

import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.exception.Web3Exception;

final class Web3Paths {
    static final String CIRCLE_TOKEN = "X-Circle-User-Token";
    static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private Web3Paths() {}

    static long participationId(String value) {
        try {
            long id = Long.parseLong(value);
            if (id > 0) return id;
        } catch (NumberFormatException ignored) {
            // 아래의 같은 입력 오류로 처리한다.
        }
        throw new Web3Exception(Web3ErrorCode.INVALID, "뱃표 번호를 확인해 주세요.");
    }

    static int photoIndex(String value) {
        try {
            int index = Integer.parseInt(value);
            if (index >= 0) return index;
        } catch (NumberFormatException ignored) {
            // 아래의 같은 입력 오류로 처리한다.
        }
        throw new Web3Exception(Web3ErrorCode.INVALID, "사진 번호를 확인해 주세요.");
    }
}
