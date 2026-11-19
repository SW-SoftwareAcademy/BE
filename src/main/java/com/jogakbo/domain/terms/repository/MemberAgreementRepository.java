package com.jogakbo.domain.terms.repository;

import com.jogakbo.domain.terms.entity.MemberAgreement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MemberAgreementRepository extends JpaRepository<MemberAgreement, Long> {
    Optional<MemberAgreement> findByMemberIdAndTermsIdAndAgreedTrue(Long memberId, String termsId);
    List<MemberAgreement> findByMemberIdAndTermsIdIn(Long memberId, Collection<String> termsIds);
}
