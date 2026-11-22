package com.jogakbo.domain.artist.service;

import com.jogakbo.domain.artist.entity.ArtistRequest;
import com.jogakbo.domain.artist.repository.ArtistRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Optional;

@Component
@RequiredArgsConstructor
class ArtistNameChanges {
    private final ArtistRequestRepository requests;

    Optional<LocalDateTime> lastApproved(Long memberId) {
        return requests.findFirstByMemberIdAndTypeAndStatusAndReviewedAtIsNotNullOrderByReviewedAtDescIdDesc(
                memberId, ArtistRequest.Type.NAME_CHANGE, ArtistRequest.Status.APPROVED)
                .map(ArtistRequest::getReviewedAt);
    }

    boolean canChange(Long memberId, LocalDateTime now) {
        return lastApproved(memberId).map(at -> !now.isBefore(at.plusDays(30))).orElse(true);
    }
}
