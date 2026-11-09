package com.jogakbo.domain.auth.repository;

import com.jogakbo.domain.auth.entity.EmailVerification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

import java.util.Optional;

public interface EmailVerificationRepository extends JpaRepository<EmailVerification, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.transaction.annotation.Transactional
    Optional<EmailVerification> findFirstByEmailOrderByIdDesc(String email);

    Optional<EmailVerification> findTopByEmailOrderByCreatedAtDesc(String email);

    Optional<EmailVerification> findTopByEmailAndVerifiedAtIsNotNullAndConsumedAtIsNullOrderByCreatedAtDesc(String email);
}
