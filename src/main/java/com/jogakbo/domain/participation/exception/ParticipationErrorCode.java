package com.jogakbo.domain.participation.exception;

import com.jogakbo.global.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ParticipationErrorCode implements BaseErrorCode {
    QUANTITY_LIMIT(HttpStatus.BAD_REQUEST, "PARTICIPATION400_01", "1인 최대 수량을 넘었습니다."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "PARTICIPATION404_01", "뱃표를 찾을 수 없습니다."),
    ALREADY_PARTICIPATING(HttpStatus.CONFLICT, "PARTICIPATION409_01", "이미 탑승한 공동제작입니다."),
    COUNTRY_UNAVAILABLE(HttpStatus.CONFLICT, "PARTICIPATION409_02", "현재 위치로는 갈 수 없는 공동제작입니다."),
    BOARDING_UNAVAILABLE(HttpStatus.CONFLICT, "PARTICIPATION409_03", "지금은 탑승할 수 없는 공동제작입니다."),
    ALREADY_PAID(HttpStatus.CONFLICT, "PARTICIPATION409_04", "결제한 뒤에는 탑승을 취소할 수 없습니다."),
    CANCELLATION_UNAVAILABLE(HttpStatus.CONFLICT, "PARTICIPATION409_04", "지금은 탑승을 취소할 수 없습니다."),
    RECEIPT_UNAVAILABLE(HttpStatus.CONFLICT, "PARTICIPATION409_05", "아직 수령 확인을 할 수 없는 뱃표입니다."),
    PAYMENT_METHOD_NOT_FOUND(HttpStatus.NOT_FOUND, "PAYMENT404_01", "결제 수단을 찾을 수 없습니다."),
    PAYMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "PAYMENT404_02", "결제 정보를 찾을 수 없습니다."),
    CARD_CHECKOUT_UNAVAILABLE(HttpStatus.CONFLICT, "PAYMENT409_06", "지금은 이 뱃표를 카드로 결제할 수 없습니다."),
    CARD_APPROVAL_CONFIRMABLE(HttpStatus.CONFLICT, "PAYMENT409_07", "이 승인은 지금 확인하면 결제가 확정됩니다. 승인 재확인을 먼저 사용해 주세요."),
    USDC_UNAVAILABLE(HttpStatus.CONFLICT, "PAYMENT409_05", "현재 위치에서는 USDC로 결제할 수 없습니다."),
    CARD_PROVIDER_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "PAYMENT503_01", "결제 대행사 응답을 확인하지 못했습니다."),
    CARD_CHARGE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "PAYMENT503_02", "카드 청구 금액을 확정하지 못했습니다."),
    REFUND_NOT_FOUND(HttpStatus.NOT_FOUND, "REFUND404_01", "환불 정보를 찾을 수 없습니다."),
    REFUND_CONFLICT(HttpStatus.CONFLICT, "REFUND409_01", "지금 상태에서는 이 환불 처리를 할 수 없습니다. 최신 정보를 다시 확인해 주세요."),
    INVALID_PAYMENT_WEBHOOK(HttpStatus.UNAUTHORIZED, "PAYMENT401_01", "결제 알림을 검증할 수 없습니다.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
