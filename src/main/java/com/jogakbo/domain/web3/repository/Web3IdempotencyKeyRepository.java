package com.jogakbo.domain.web3.repository;

import com.jogakbo.domain.web3.entity.Web3IdempotencyKey;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;

public interface Web3IdempotencyKeyRepository extends JpaRepository<Web3IdempotencyKey, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Web3IdempotencyKey> findLockedByMemberIdAndKeyHash(Long memberId, String keyHash);
}
