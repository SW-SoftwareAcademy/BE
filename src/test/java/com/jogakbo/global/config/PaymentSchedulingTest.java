package com.jogakbo.global.config;

import com.jogakbo.domain.web3.chain.Web3Scheduling;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentSchedulingTest {
    @Test
    void blockedRecoveryDoesNotDelayDefaultTasksWithOrWithoutWeb3() {
        for (boolean web3Enabled : new boolean[]{false, true}) {
            new ApplicationContextRunner().withUserConfiguration(PaymentScheduling.class, Web3Scheduling.class)
                    .withPropertyValues("WEB3_SYNC_ENABLED=" + web3Enabled).run(context -> {
                        assertThat(context).hasNotFailed();
                        var recovery = context.getBean("cardApprovalRecoveryTaskScheduler", ThreadPoolTaskScheduler.class);
                        var normal = context.getBean("taskScheduler", ThreadPoolTaskScheduler.class);
                        assertThat(recovery).isNotSameAs(normal);
                        var started = new CountDownLatch(1);
                        var release = new CountDownLatch(1);
                        var completed = new CountDownLatch(1);
                        try {
                            recovery.execute(() -> {
                                started.countDown();
                                try { release.await(5, TimeUnit.SECONDS); }
                                catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
                            });
                            assertThat(started.await(2, TimeUnit.SECONDS)).isTrue();
                            normal.schedule(completed::countDown, Instant.now());
                            assertThat(completed.await(2, TimeUnit.SECONDS)).isTrue();
                        } finally {
                            release.countDown();
                        }
                    });
        }
    }
}
