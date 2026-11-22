package com.jogakbo.domain.survey.repository;

import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.survey.entity.SurveyResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SurveyResponseRepository extends Repository<SurveyResponse, Long> {
    SurveyResponse save(SurveyResponse response);
    void delete(SurveyResponse response);
    Optional<SurveyResponse> findBySurveyIdAndMemberId(Long surveyId, Long memberId);

    List<SurveyResponse> findAllByMemberIdAndSurveyIdIn(Long memberId, Collection<Long> surveyIds);

    @EntityGraph(attributePaths = {"survey", "survey.artist", "survey.resultProject"})
    Page<SurveyResponse> findAllByMemberIdOrderByRespondedAtDescIdDesc(Long memberId, Pageable page);

    long countByMemberId(Long memberId);

    @EntityGraph(attributePaths = "member")
    Page<SurveyResponse> findAllBySurveyIdOrderByRespondedAtDescIdDesc(Long surveyId, Pageable page);

    @Query("""
            select r.member from SurveyResponse r where r.survey.id = :surveyId
            and r.member.role = USER and r.member.status = ACTIVE order by r.id
            """)
    List<Member> findActiveRespondents(Long surveyId);

    @Query("""
            select r.countryCode as countryCode, count(r) as respondentCount, sum(r.quantity) as quantity
            from SurveyResponse r where r.survey.id = :surveyId
            group by r.countryCode order by sum(r.quantity) desc, r.countryCode asc
            """)
    List<CountryTotal> totalsByCountry(Long surveyId);

    @Query("""
            select r.survey.id as surveyId, count(r) as respondentCount, sum(r.quantity) as requestedQuantity
            from SurveyResponse r where r.survey.id in :surveyIds group by r.survey.id
            """)
    List<SurveyTotal> totalsBySurvey(Collection<Long> surveyIds);

    interface CountryTotal {
        String getCountryCode();
        long getRespondentCount();
        long getQuantity();
    }

    interface SurveyTotal {
        Long getSurveyId();
        long getRespondentCount();
        long getRequestedQuantity();
    }
}
