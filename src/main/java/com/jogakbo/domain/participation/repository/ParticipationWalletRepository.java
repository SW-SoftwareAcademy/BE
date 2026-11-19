package com.jogakbo.domain.participation.repository;

import com.jogakbo.domain.participation.entity.ParticipationWallet;
import org.springframework.data.repository.Repository;

import java.util.Optional;

public interface ParticipationWalletRepository extends Repository<ParticipationWallet, Long> {
    Optional<ParticipationWallet> findByMemberId(Long memberId);
}
