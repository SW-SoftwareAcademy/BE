package com.jogakbo.domain.auth.repository;

import com.jogakbo.domain.auth.entity.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.Optional;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, String> {
    @Query("select t.memberId from RefreshToken t where t.tokenHash = :hash")
    Optional<Long> findMemberIdByHash(String hash);
}

