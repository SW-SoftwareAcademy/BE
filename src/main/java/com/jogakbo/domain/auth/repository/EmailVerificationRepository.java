package com.jogakbo.domain.auth.repository;

import com.jogakbo.domain.auth.entity.EmailVerification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface EmailVerificationRepository extends JpaRepository<EmailVerification, Long> {

    Optional<EmailVerification> findTopByEmailOrderByCreatedAtDesc(String email);

    Optional<EmailVerification> findTopByEmailAndVerifiedAtIsNotNullAndConsumedAtIsNullOrderByCreatedAtDesc(String email);
}
