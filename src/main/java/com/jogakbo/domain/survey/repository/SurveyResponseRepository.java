package com.jogakbo.domain.survey.repository;

import com.jogakbo.domain.survey.entity.SurveyResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;

public interface SurveyResponseRepository extends Repository<SurveyResponse, Long> {
    SurveyResponse save(SurveyResponse response);
    void delete(SurveyResponse response);
    Optional<SurveyResponse> findBySurveyIdAndMemberId(Long surveyId, Long memberId);

    @EntityGraph(attributePaths = {"survey", "survey.artist", "survey.resultProject"})
    Page<SurveyResponse> findAllByMemberIdOrderByRespondedAtDescIdDesc(Long memberId, Pageable page);

    long countByMemberId(Long memberId);

    @Query("""
            select r.countryCode as countryCode, count(r) as respondentCount, sum(r.quantity) as quantity
            from SurveyResponse r where r.survey.id = :surveyId
            group by r.countryCode order by sum(r.quantity) desc, r.countryCode asc
            """)
    List<CountryTotal> totalsByCountry(Long surveyId);

    interface CountryTotal {
        String getCountryCode();
        long getRespondentCount();
        long getQuantity();
    }
}
