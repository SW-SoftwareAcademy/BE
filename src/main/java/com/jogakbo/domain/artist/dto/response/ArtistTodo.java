package com.jogakbo.domain.artist.dto.response;

import com.jogakbo.domain.translation.dto.TranslationView;
import com.fasterxml.jackson.annotation.JsonProperty;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.DiscriminatorMapping;

import java.time.LocalDateTime;
import java.util.List;

/** 작가 홈 할 일. type으로 종류를 구분하며 종류마다 필드가 다르다. */
@Schema(name = "ArtistTodo", oneOf = {ArtistTodo.PaymentReminder.class, ArtistTodo.Shipment.class, ArtistTodo.Proposal.class},
        discriminatorProperty = "type", discriminatorMapping = {
        @DiscriminatorMapping(value = "PAYMENT_REMINDER", schema = ArtistTodo.PaymentReminder.class),
        @DiscriminatorMapping(value = "SHIPMENT", schema = ArtistTodo.Shipment.class),
        @DiscriminatorMapping(value = "PROPOSAL", schema = ArtistTodo.Proposal.class)})
public sealed interface ArtistTodo {
    @JsonProperty("type")
    @Schema(description = "할 일 종류", allowableValues = {"PAYMENT_REMINDER", "SHIPMENT", "PROPOSAL"})
    String type();

    @Schema(name = "ArtistTodoPaymentReminder", description = "결제 진행 중인 공동제작의 결제 다시 알리기")
    @TranslationView(type="PROJECT",id="projectId",fields={"title"})
    record PaymentReminder(@Schema(allowableValues = "PAYMENT_REMINDER") String type, Long projectId, String title, long version,
                           @Schema(description = "배 관리의 결제 대기 목록과 같은 뱃표 건수. 알림 발송 가능 인원과 다를 수 있습니다") long pendingCount,
                           @Schema(description = "배 관리의 결제 대기 목록 수량 합계. 발송 가능 여부는 canRemind를 사용합니다") int pendingQuantity,
                           long paidCount, long totalCount, LocalDateTime paymentDeadline, long remainingSeconds,
                           boolean canRemind,
                           @Schema(description = "다시 보낼 수 있는 시각. 보낸 적이 없으면 null", nullable = true)
                           LocalDateTime nextReminderAvailableAt) implements ArtistTodo {}

    @Schema(name = "ArtistTodoShipment", description = "제작 완료 뒤 아직 발송하지 않은 나라")
    @TranslationView(type="PROJECT",id="projectId",fields={"title"})
    record Shipment(@Schema(allowableValues = "SHIPMENT") String type, Long projectId, String title,
                    @Schema(example = "JP") String countryCode) implements ArtistTodo {}

    @Schema(name = "ArtistTodoProposal", description = "새로 받은 굿즈 제안")
    record Proposal(@Schema(allowableValues = "PROPOSAL") String type, long newCount, List<GoodsTypeCount> goodsTypes)
            implements ArtistTodo {}

    @Schema(name = "ArtistTodoGoodsTypeCount")
    record GoodsTypeCount(@Schema(example = "KEYRING") String goodsType, long count) {}
}
