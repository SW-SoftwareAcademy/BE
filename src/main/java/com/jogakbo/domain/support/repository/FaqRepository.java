package com.jogakbo.domain.support.repository;

import com.jogakbo.domain.support.entity.Faq;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.List;

public interface FaqRepository extends Repository<Faq, Long> {
    @Query("""
            select f.id as faqId, t.question as question, t.answer as answer
            from Faq f join f.translations t
            where key(t) = :language
            order by f.displayOrder, f.id
            """)
    List<Row> findTranslated(String language);

    interface Row {
        Long getFaqId();
        String getQuestion();
        String getAnswer();
    }
}
