package com.jogakbo.domain.member.repository;

import com.jogakbo.domain.member.entity.MemberAddress;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MemberAddressRepository extends JpaRepository<MemberAddress, Long> {
    @org.springframework.data.jpa.repository.Query("select a from MemberAddress a where a.memberId = :memberId and a.deletedAt is null order by a.defaultAddress desc, a.id")
    List<MemberAddress> findAllByMemberIdOrderByDefaultAddressDescIdAsc(Long memberId);

    Optional<MemberAddress> findFirstByMemberIdAndDefaultAddressTrueAndDeletedAtIsNullOrderByIdAsc(Long memberId);

    default Optional<MemberAddress> findFirstByMemberIdAndDefaultAddressTrueOrderByIdAsc(Long memberId) {
        return findFirstByMemberIdAndDefaultAddressTrueAndDeletedAtIsNullOrderByIdAsc(memberId);
    }

    Optional<MemberAddress> findByIdAndMemberId(Long addressId, Long memberId);
}
