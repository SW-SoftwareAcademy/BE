package com.jogakbo.domain.member.repository;

import com.jogakbo.domain.member.entity.MemberAddress;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MemberAddressRepository extends JpaRepository<MemberAddress, Long> {
    List<MemberAddress> findAllByMemberIdOrderByDefaultAddressDescIdAsc(Long memberId);

    Optional<MemberAddress> findFirstByMemberIdAndDefaultAddressTrueOrderByIdAsc(Long memberId);

    Optional<MemberAddress> findByIdAndMemberId(Long addressId, Long memberId);
}
