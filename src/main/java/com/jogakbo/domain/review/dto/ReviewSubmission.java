package com.jogakbo.domain.review.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;

public final class ReviewSubmission {
    private ReviewSubmission(){}
    @Schema(name="ReviewSubmissionRatings")
    public record Ratings(@NotBlank @Schema(allowableValues={"만족해요","보통이에요","아쉬워요"}) String goods,
                          @NotBlank @Schema(allowableValues={"잘 지켰어요","조금 늦었어요","많이 늦었어요"}) String schedule,
                          @NotBlank @Schema(allowableValues={"친절했어요","보통이에요","아쉬워요"}) String communication){}
    @Schema(name="ReviewSubmissionCreate")
    public record Create(@NotNull @Valid Ratings ratings,@NotBlank @Size(min=10,max=500) String content,
                         @Size(max=5) @Schema(description="본인이 REVIEW_IMAGE로 업로드한 URL. 최대5개") List<@NotBlank String> imageUrls){}
    @Schema(name="ReviewSubmissionState")
    public record State(Long participationId,Long reviewId,boolean written,boolean canWrite,Ratings ratings,
                        String content,List<String> imageUrls,LocalDateTime createdAt){}
}
