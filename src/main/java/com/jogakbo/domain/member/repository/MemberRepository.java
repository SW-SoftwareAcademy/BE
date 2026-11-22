package com.jogakbo.domain.member.repository;

import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;

import java.util.Optional;

public interface MemberRepository extends JpaRepository<Member, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Member m where m.id = :id")
    Optional<Member> findLockedById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Member m where m.email = :email")
    Optional<Member> findLockedByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByMemberTypeAndNameKey(MemberType memberType, String nameKey);
    boolean existsByMemberTypeAndNameKeyAndIdNot(MemberType memberType, String nameKey, Long memberId);

    Optional<Member> findByEmail(String email);

    Optional<Member> findByGoogleSubject(String googleSubject);

    @Query("select m.id from Member m where m.googleSubject = :googleSubject")
    Optional<Long> findIdByGoogleSubject(String googleSubject);
}
