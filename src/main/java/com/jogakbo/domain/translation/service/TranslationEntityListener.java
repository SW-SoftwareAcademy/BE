package com.jogakbo.domain.translation.service;

import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.project.entity.*;
import com.jogakbo.domain.survey.entity.Survey;
import com.jogakbo.domain.post.entity.ArtistPost;
import com.jogakbo.domain.review.entity.Review;
import com.jogakbo.domain.proposal.entity.GoodsProposal;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component @RequiredArgsConstructor
public class TranslationEntityListener {
    private final TranslationProperties config;
    private final ApplicationEventPublisher events;
    @PostPersist @PostUpdate
    public void changed(Object entity) {
        if(!config.isEnabled()) return;
        TranslationQueue.Changed event=switch(entity) {
            case Project p -> new TranslationQueue.Changed("PROJECT",p.getId());
            case Survey s -> new TranslationQueue.Changed("SURVEY",s.getId());
            case Artist a -> new TranslationQueue.Changed("ARTIST",a.getId());
            case ArtistPost p -> new TranslationQueue.Changed("POST",p.getId());
            case Review r -> new TranslationQueue.Changed("REVIEW",r.getId());
            case ProjectInquiry i -> new TranslationQueue.Changed("INQUIRY",i.getId());
            case GoodsProposal g -> new TranslationQueue.Changed("PROPOSAL",g.getId());
            default -> null;
        };
        if(event!=null && config.allows(event.type())) events.publishEvent(event);
    }
}
