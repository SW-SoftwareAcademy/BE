package com.jogakbo.domain.project.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public final class ProjectInquiryRequests {
    private ProjectInquiryRequests() {}

    public record Create(@NotBlank @Size(max = 2000) String content, @NotNull Boolean secret) {
        public Create { content = content == null ? null : content.strip(); }
    }

    public record Answer(@NotBlank @Size(max = 5000) String content,
                         @NotNull @PositiveOrZero Long expectedVersion) {
        public Answer { content = content == null ? null : content.strip(); }
    }
}
