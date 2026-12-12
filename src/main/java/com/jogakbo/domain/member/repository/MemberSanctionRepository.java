package com.jogakbo.domain.member.repository;

import com.jogakbo.domain.member.entity.MemberSanction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MemberSanctionRepository extends JpaRepository<MemberSanction, Long> {
    Optional<MemberSanction> findByActorIdAndKeyHash(Long actorId, String keyHash);
    Optional<MemberSanction> findFirstByMemberIdAndTypeOrderByCreatedAtDescIdDesc(Long memberId, MemberSanction.Type type);

    List<MemberSanction> findByMemberIdOrderByCreatedAtDescIdDesc(Long memberId);
}
