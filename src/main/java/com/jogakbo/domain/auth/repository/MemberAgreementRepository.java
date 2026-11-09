package com.jogakbo.domain.auth.repository;

import com.jogakbo.domain.auth.entity.MemberAgreement;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MemberAgreementRepository extends JpaRepository<MemberAgreement, Long> {}

