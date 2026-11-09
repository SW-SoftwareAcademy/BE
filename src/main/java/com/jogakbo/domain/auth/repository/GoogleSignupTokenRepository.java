package com.jogakbo.domain.auth.repository;

import com.jogakbo.domain.auth.entity.GoogleSignupToken;
import org.springframework.data.jpa.repository.*;
import jakarta.persistence.LockModeType;
import java.util.Optional;

public interface GoogleSignupTokenRepository extends JpaRepository<GoogleSignupToken, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from GoogleSignupToken t where t.tokenHash = :hash")
    Optional<GoogleSignupToken> findLockedByHash(String hash);
}

