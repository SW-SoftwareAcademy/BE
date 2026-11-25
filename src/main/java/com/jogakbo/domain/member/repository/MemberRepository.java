package com.jogakbo.domain.member.repository;

import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;

import java.time.LocalDateTime;
import java.util.List;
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

    @Query("""
            select m.id from Member m
            where m.status = com.jogakbo.domain.member.entity.MemberStatus.SUSPENDED
              and m.suspendedUntil is not null and m.suspendedUntil <= :now
            order by m.id
            """)
    List<Long> findExpiredSuspensionIds(LocalDateTime now, org.springframework.data.domain.Pageable page);
}
