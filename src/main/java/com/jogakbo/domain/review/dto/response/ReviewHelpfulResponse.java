package com.jogakbo.domain.review.dto.response;

public record ReviewHelpfulResponse(Long reviewId, boolean helpful, int helpfulCount) {}
