package com.jogakbo.domain.translation;

import com.jogakbo.domain.translation.service.*;
import com.jogakbo.domain.translation.repository.TranslationStore;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class TranslationQueryTest {
    @Test void queueRejectionDoesNotFailReadOrExposeOldText() {
        var config=new TranslationProperties(); config.setEnabled(true);
        var store=mock(TranslationStore.class); var access=mock(TranslationSources.class);
        var publisher=mock(ApplicationEventPublisher.class);
        var source=new TranslationSource("POST",1,Map.of("content","현재 원문"));
        when(access.visible(List.of(source))).thenReturn(Set.of(source.key()));
        when(store.read(List.of(source),"en")).thenReturn(List.of());
        doThrow(new IllegalStateException("queue rejected")).when(publisher).publishEvent(any(Object.class));
        var result=new TranslationQuery(config,store,access,publisher).read(List.of(source),"en").getFirst();
        assertThat(result.status()).isEqualTo("PENDING"); assertThat(result.fields()).isEmpty();
        verify(publisher).publishEvent(any(TranslationQueue.Missing.class));
    }
    @Test void disabledPublishesNoEventsAndDoesNotReadTranslations() {
        var config=new TranslationProperties();
        var store=mock(TranslationStore.class); var access=mock(TranslationSources.class);
        var publisher=mock(ApplicationEventPublisher.class);
        var source=new TranslationSource("POST",1,Map.of("content","원문"));
        when(access.visible(List.of(source))).thenReturn(Set.of(source.key()));
        var result=new TranslationQuery(config,store,access,publisher).read(List.of(source),"fil").getFirst();
        assertThat(result.status()).isEqualTo("UNAVAILABLE"); assertThat(result.language()).isEqualTo("en");
        verifyNoInteractions(publisher); verify(store).read(List.of(),"en");
    }
}
