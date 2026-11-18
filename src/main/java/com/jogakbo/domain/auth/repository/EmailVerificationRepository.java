package com.jogakbo.domain.auth.repository;

import com.jogakbo.domain.auth.entity.EmailVerification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import java.time.LocalDateTime;
import jakarta.persistence.LockModeType;

import java.util.Optional;

public interface EmailVerificationRepository extends JpaRepository<EmailVerification, Long> {

    @Modifying
    @Query(value = "insert into email_verifications "
            + "(email, code_hash, expires_at, created_at, updated_at, failed_attempts, sent_count) "
            + "values (:email, '', :now, :now, :now, 0, 0) on duplicate key update email = :email", nativeQuery = true)
    void ensureExists(String email, LocalDateTime now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.transaction.annotation.Transactional
    Optional<EmailVerification> findFirstByEmailOrderByIdDesc(String email);
}
