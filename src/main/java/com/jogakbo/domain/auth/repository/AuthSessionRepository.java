package com.jogakbo.domain.auth.repository;

import com.jogakbo.domain.auth.entity.AuthSession;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface AuthSessionRepository extends JpaRepository<AuthSession, String> {
    List<AuthSession> findAllByMemberIdAndRevokedAtIsNull(Long memberId);
}

