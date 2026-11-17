package com.jogakbo.domain.participation.repository;

import com.jogakbo.domain.participation.entity.ParticipationCard;
import org.springframework.data.repository.Repository;

import java.util.Optional;

public interface ParticipationCardRepository extends Repository<ParticipationCard, Long> {
    boolean existsByIdAndMemberIdAndDeletedAtIsNull(Long id, Long memberId);
    Optional<ParticipationCard> findByIdAndMemberId(Long id, Long memberId);
}
