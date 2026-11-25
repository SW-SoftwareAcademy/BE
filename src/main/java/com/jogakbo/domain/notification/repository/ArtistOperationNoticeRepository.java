package com.jogakbo.domain.notification.repository;

import com.jogakbo.domain.notification.entity.ArtistOperationNotice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ArtistOperationNoticeRepository extends JpaRepository<ArtistOperationNotice, Long> {
    Optional<ArtistOperationNotice> findByActorIdAndKeyHash(Long actorId, String keyHash);

    List<ArtistOperationNotice> findByFollowUpDueAtIsNotNullOrderBySentAtAscIdAsc();
}
