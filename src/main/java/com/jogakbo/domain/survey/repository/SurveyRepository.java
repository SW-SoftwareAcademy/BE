package com.jogakbo.domain.survey.repository;

import com.jogakbo.domain.survey.entity.Survey;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SurveyRepository extends Repository<Survey, Long> {
    Survey save(Survey survey);

    @EntityGraph(attributePaths = {"artist", "resultProject"})
    Optional<Survey> findById(Long id);

    @EntityGraph(attributePaths = "artist")
    List<Survey> findAllByIdIn(Collection<Long> ids);

    List<Survey> findAllByArtistId(Long artistId);

    Optional<Survey> findByArtistIdAndRegistrationKey(Long artistId, String registrationKey);

    Optional<Survey> findByIdAndArtistId(Long id, Long artistId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Survey> findLockedByIdAndArtistId(Long id, Long artistId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Survey> findLockedById(Long id);

}
