package com.jogakbo.domain.translation.service;
import org.springframework.context.annotation.*;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
@Configuration
public class TranslationConfiguration {
    @Bean(name="translationExecutor")
    public ThreadPoolTaskExecutor executor() {
        var executor=new ThreadPoolTaskExecutor(); executor.setCorePoolSize(1); executor.setMaxPoolSize(1);
        executor.setQueueCapacity(128); executor.setThreadNamePrefix("translation-"); return executor;
    }
}
