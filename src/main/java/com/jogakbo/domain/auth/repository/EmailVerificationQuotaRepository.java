package com.jogakbo.domain.auth.repository;

import com.jogakbo.domain.auth.entity.EmailVerificationQuota;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import java.util.Optional;

public interface EmailVerificationQuotaRepository extends JpaRepository<EmailVerificationQuota, String> {
    // The unique email row serializes even concurrent first sends across application instances.
    @Modifying
    @Query(value = "insert into email_verification_quotas (email, sent_count) values (:email, 0) "
            + "on duplicate key update email = :email", nativeQuery = true)
    void ensureExists(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select q from EmailVerificationQuota q where q.email = :email")
    Optional<EmailVerificationQuota> findLockedByEmail(String email);
}
