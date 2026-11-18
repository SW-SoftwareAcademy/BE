package com.jogakbo.domain.terms.repository;

import com.jogakbo.domain.terms.entity.PublishedTerms;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Collection;
import java.util.List;

public interface PublishedTermsRepository extends JpaRepository<PublishedTerms, String> {
    @Lock(LockModeType.PESSIMISTIC_READ)
    List<PublishedTerms> findByTermsIdInOrderByTermsId(Collection<String> termsIds);
}
