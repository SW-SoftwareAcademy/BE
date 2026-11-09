package com.jogakbo.domain.auth.repository;

import com.jogakbo.domain.auth.entity.RejoinRestriction;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RejoinRestrictionRepository extends JpaRepository<RejoinRestriction, String> {}

