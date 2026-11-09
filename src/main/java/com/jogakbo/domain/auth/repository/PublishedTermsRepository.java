package com.jogakbo.domain.auth.repository;

import com.jogakbo.domain.auth.entity.PublishedTerms;
import org.springframework.data.jpa.repository.*;
import jakarta.persistence.LockModeType;
import java.util.List;

public interface PublishedTermsRepository extends JpaRepository<PublishedTerms, String> {
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select t from PublishedTerms t order by t.termsId")
    List<PublishedTerms> findPublishedForSignup();
}

