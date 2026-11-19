package com.jogakbo.domain.participation.service;

import com.jogakbo.domain.project.repository.ProjectRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Slf4j
@Component
@Profile("!test")
@EnableScheduling
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.participation.scheduling-enabled", havingValue = "true", matchIfMissing = true)
public class FundingLifecycleScheduler {
    private final ProjectRepository projects;
    private final FundingLifecycleService lifecycle;

    @Scheduled(fixedDelayString = "${app.participation.lifecycle-delay-ms:30000}")
    public void advanceDueProjects() {
        LocalDateTime now = LocalDateTime.now();
        long afterId = 0;
        while (true) {
            var ids = projects.findLifecycleCandidates(afterId, now, PageRequest.of(0, 100));
            if (ids.isEmpty()) {
                return;
            }
            for (Long id : ids) {
                try {
                    lifecycle.advance(id, now);
                } catch (RuntimeException exception) {
                    log.error("공동제작 자동 전환 실패. projectId={}", id, exception);
                }
            }
            afterId = ids.getLast();
        }
    }
}
