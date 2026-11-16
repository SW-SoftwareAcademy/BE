package com.jogakbo.domain.project.dto.response;

import com.jogakbo.domain.project.entity.ProjectUpdate;

import java.time.LocalDateTime;
import java.util.List;

public record ProjectUpdatesResponse(List<Update> updates) {
    public record Update(Long updateId, ProjectUpdate.Type type, String title, String description,
                         List<String> imageUrls, LocalDateTime createdAt) {
        public static Update from(ProjectUpdate update) {
            return new Update(update.getId(), update.getUpdateType(), update.getTitle(), update.getDescription(),
                    update.getImageUrls(), update.getCreatedAt());
        }
    }
}
