package com.jogakbo.domain.participation.controller;

import com.jogakbo.domain.participation.dto.response.CardCheckout;
import com.jogakbo.domain.participation.service.CardCheckoutService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.GlobalErrorCode;
import com.jogakbo.global.exception.InvalidInputException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;
import java.util.regex.Pattern;

@RestController
@Profile("dev & !prod")
@ConditionalOnProperty(name = "server.address", havingValue = "127.0.0.1")
@Tag(name = "CardPayment")
public class SandboxPaymentController {
    public static final String PATH = "/payments/{paymentId}/pre-register";
    private static final Pattern TEST_ORDER_ID = Pattern.compile("jogakbo-demo-[a-f0-9]{32}");
    private final CardCheckoutService checkout;
    private final String sandboxChannelKey;

    public SandboxPaymentController(CardCheckoutService checkout,
            @Value("${app.portone.sandbox-channel-key:}") String sandboxChannelKey) {
        this.checkout = checkout;
        this.sandboxChannelKey = sandboxChannelKey;
    }

    @Operation(summary = "포트원 결제 정보 사전 등록 (로컬 테스트)", description = """
            USD 1.00 테스트 주문을 포트원에 사전 등록합니다. `paymentId`에 `new`를 넣으면 새 ID를 발급합니다.
            기존 테스트 주문을 다시 요청하려면 응답의 `data.paymentId`를 넣으세요. 요청 본문은 비웁니다.
            응답의 `data`를 포트원 SDK에 전달할 수 있습니다. 조각보 결제 DB에는 저장하지 않습니다.
            """, security = {})
    @PostMapping(PATH)
    public BaseResponse<CardCheckout.PgPayment> register(
            @Parameter(example = "new") @PathVariable String paymentId,
            HttpServletRequest request) {
        String origin = request.getHeader("Origin");
        int port = request.getServerPort();
        if (!("http://localhost:" + port).equals(origin) && !("http://127.0.0.1:" + port).equals(origin)) {
            throw new CustomException(GlobalErrorCode.ACCESS_DENIED);
        }
        boolean newOrder = "new".equals(paymentId);
        if (!newOrder && !TEST_ORDER_ID.matcher(paymentId).matches()) {
            throw new InvalidInputException("paymentId에 new 또는 응답에서 받은 테스트 주문 ID를 넣으세요.");
        }
        String orderId = newOrder ? "jogakbo-demo-" + UUID.randomUUID().toString().replace("-", "") : paymentId;
        return BaseResponse.success(checkout.registerSandbox(orderId, sandboxChannelKey));
    }
}
