package com.jogakbo.domain.post.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record PostCreateRequest(@Size(max = 10) List<@NotNull @Positive Long> imageFileIds,
                                @NotBlank @Size(max = 2000) String content, LinkType linkType,
                                @Positive Long linkedProjectId, boolean notifyParticipants, Milestone productionMilestone) {
    public enum LinkType { PROJECT }
    public enum Milestone { SAMPLE_COMPLETED }
}
