package com.jogakbo.domain.auth.repository;

import com.jogakbo.domain.auth.entity.PasswordResetToken;
import org.springframework.data.jpa.repository.*;
import java.util.List;
import java.util.Optional;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, String> {
    List<PasswordResetToken> findAllByMemberIdAndConsumedAtIsNullAndInvalidatedAtIsNull(Long memberId);

    @Query("select t.memberId from PasswordResetToken t where t.tokenHash = :hash")
    Optional<Long> findMemberIdByHash(String hash);
}

