package com.jogakbo.domain.member.repository;

import com.jogakbo.domain.member.entity.AdminMemberMemo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AdminMemberMemoRepository extends JpaRepository<AdminMemberMemo, Long> {
    Optional<AdminMemberMemo> findByAuthorIdAndKeyHash(Long authorId, String keyHash);

    List<AdminMemberMemo> findByMemberIdOrderByCreatedAtDescIdDesc(Long memberId);
}
