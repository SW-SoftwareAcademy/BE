package com.jogakbo.domain.participation.service;

import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.repository.ProjectCountryRepository;
import com.jogakbo.domain.project.repository.ProjectRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FundingLifecycleSchedulerTest {
    @Test
    void keepsCandidateCutoffAcrossPagesAndUsesCurrentTimeEntryPointForEachProject() {
        ProjectRepository projects = mock(ProjectRepository.class);
        FundingLifecycleService lifecycle = mock(FundingLifecycleService.class);
        when(projects.findLifecycleCandidates(anyLong(), any(), any()))
                .thenReturn(List.of(1L, 2L)).thenReturn(List.of());
        var scheduler = new FundingLifecycleScheduler(projects, lifecycle);

        scheduler.advanceDueProjects();

        var cutoffs = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(projects).findLifecycleCandidates(eq(0L), cutoffs.capture(), any(Pageable.class));
        verify(projects).findLifecycleCandidates(eq(2L), cutoffs.capture(), any(Pageable.class));
        assertThat(cutoffs.getAllValues().get(1)).isEqualTo(cutoffs.getAllValues().getFirst());
        verify(lifecycle).advance(1L);
        verify(lifecycle).advance(2L);
    }

    @Test
    void readsProcessingTimeAfterAcquiringProjectLock() {
        ProjectRepository projects = mock(ProjectRepository.class);
        Project project = mock(Project.class);
        PaymentLifecycleService payments = mock(PaymentLifecycleService.class);
        var lifecycle = new FundingLifecycleService(projects, mock(ProjectCountryRepository.class),
                mock(ParticipationRepository.class), mock(TicketPaymentOpening.class), payments, mock(PaymentRefundService.class));
        var lockAcquired = new AtomicBoolean();
        LocalDateTime batchTime = LocalDateTime.of(2026, 11, 19, 12, 0);
        LocalDateTime processingTime = batchTime.plusMinutes(5);
        when(projects.findLockedByIdAndStatusIn(1L, Set.of(ProjectStatus.RECRUITING, ProjectStatus.PAYMENT)))
                .thenAnswer(invocation -> {
                    lockAcquired.set(true);
                    return Optional.of(project);
                });
        when(project.getStatus()).thenReturn(ProjectStatus.PAYMENT);

        try (var time = mockStatic(LocalDateTime.class)) {
            time.when(LocalDateTime::now).thenAnswer(invocation ->
                    lockAcquired.get() ? processingTime : batchTime);
            lifecycle.advance(1L);
        }

        verify(payments).advance(project, processingTime);
    }
}
