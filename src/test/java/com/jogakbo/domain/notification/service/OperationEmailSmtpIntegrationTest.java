package com.jogakbo.domain.notification.service;

import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.notification.entity.OperationEmail;
import com.jogakbo.domain.notification.repository.OperationEmailRepository;
import com.jogakbo.support.LoopbackSmtpServer;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = {
        "spring.datasource.url=${NOTIFICATION_TEST_DB_URL:jdbc:h2:mem:operation_email_smtp;MODE=MySQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.driver-class-name=${NOTIFICATION_TEST_DB_DRIVER:org.h2.Driver}",
        "spring.datasource.username=${NOTIFICATION_TEST_DB_USERNAME:sa}", "spring.datasource.password=${NOTIFICATION_TEST_DB_PASSWORD:}",
        "spring.jpa.hibernate.ddl-auto=${NOTIFICATION_TEST_DDL_AUTO:create-drop}", "logging.level.org.hibernate.SQL=OFF",
        "spring.mail.host=127.0.0.1", "spring.mail.username=smtp-test-user", "spring.mail.password=smtp-test-password",
        "spring.mail.properties.mail.smtp.auth=true", "spring.mail.properties.mail.smtp.starttls.enable=false",
        "spring.mail.properties.mail.smtp.localhost=jogakbo-test.local",
        "spring.mail.properties.mail.from=sender@example.test",
        "spring.mail.properties.mail.smtp.starttls.required=false", "spring.mail.properties.mail.smtp.connectiontimeout=1500",
        "spring.mail.properties.mail.smtp.timeout=1500", "spring.mail.properties.mail.smtp.writetimeout=1500",
        "app.mail.from=sender@example.test", "app.settlement.repair-enabled=false", "app.participation.scheduling-enabled=false"
})
@ActiveProfiles({"dev", "test"})
class OperationEmailSmtpIntegrationTest {
    static final LoopbackSmtpServer smtp = startSmtp();
    @DynamicPropertySource static void port(DynamicPropertyRegistry properties) { properties.add("spring.mail.port", smtp::port); }
    @AfterAll static void closeSmtp() throws IOException { smtp.close(); }
    @Autowired OperationEmailService service;
    @Autowired OperationEmailDelivery delivery;
    @Autowired OperationEmailRepository emails;
    @Autowired MemberRepository members;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager manager;
    @MockitoBean(name = "notificationPushExecutor") TaskExecutor executor;
    final List<Runnable> pending = new CopyOnWriteArrayList<>();

    @BeforeEach void resetReceiver() {
        emails.deleteAll(); smtp.reset(); pending.clear();
        doAnswer(call -> { pending.add(call.getArgument(0)); return null; }).when(executor).execute(any(Runnable.class));
    }
    @Test void sendsOnlyAfterCommitWithAuthenticatedSmtpAndUnicodeMime() throws Exception {
        Member member = member();
        Long id = new TransactionTemplate(manager).execute(status -> {
            var email = service.queue(member.getId(), "SUPPORT_ANSWER", 100L, "お問い合わせ 답변", "안녕하세요\n日本語\nSalamat po");
            assertThat(pending).isEmpty(); assertThat(smtp.submissionCount()).isZero(); return email.getId();
        });
        assertThat(pending).hasSize(1); runPending();
        var received = smtp.receive(Duration.ofSeconds(2)); assertThat(received).isNotNull();
        assertThat(received.recipients()).containsExactly("<" + member.getEmail() + ">");
        var message = received.message(); assertThat(message.getSubject()).isEqualTo("お問い合わせ 답변");
        assertThat(message.getContent().toString()).contains("안녕하세요", "日本語", "Salamat po");
        assertThat(smtp.authenticationCount()).isEqualTo(1);
        assertThat(emails.findById(id).orElseThrow().getStatus()).isEqualTo(OperationEmail.Status.SENT);
        assertThat(emails.findById(id).orElseThrow().getAttempts()).isEqualTo(1);
        delivery.deliver(id); assertThat(smtp.submissionCount()).isEqualTo(1);
    }
    @Test void rolledBackDomainTransactionSendsNothingAndLeavesNoOutbox() {
        Member member = member();
        Long id = new TransactionTemplate(manager).execute(status -> {
            Long created = service.queue(member.getId(), "SETTLEMENT_COMPLETED", 101L, "정산", "test").getId();
            status.setRollbackOnly(); return created;
        });
        assertThat(emails.findById(id)).isEmpty(); assertThat(pending).isEmpty(); assertThat(smtp.submissionCount()).isZero();
    }
    @Test void transientSmtpFailureRetainsOutboxAndRetrySendsOnce() throws Exception {
        smtp.replyWith(451); Long id = queue("SUPPORT_ANSWER"); runPending();
        var failed = emails.findById(id).orElseThrow();
        assertThat(failed.getStatus()).isEqualTo(OperationEmail.Status.FAILED); assertThat(failed.getAttempts()).isEqualTo(1);
        assertThat(failed.getLastError()).isEqualTo("MailSendException");
        smtp.replyWith(250); delivery.retry();
        var sent = emails.findById(id).orElseThrow(); assertThat(sent.getStatus()).isEqualTo(OperationEmail.Status.SENT);
        assertThat(sent.getAttempts()).isEqualTo(2); assertThat(sent.getLastError()).isNull();
        assertThat(smtp.receive(Duration.ofSeconds(1))).isNotNull(); delivery.retry(); assertThat(smtp.submissionCount()).isEqualTo(2);
    }
    @Test void permanentSmtpFailureStopsAtThreeAttempts() {
        smtp.replyWith(550); Long id = queue("SETTLEMENT_ON_HOLD"); runPending();
        delivery.retry(); delivery.retry(); delivery.retry(); delivery.deliver(id);
        var failed = emails.findById(id).orElseThrow(); assertThat(failed.getStatus()).isEqualTo(OperationEmail.Status.FAILED);
        assertThat(failed.getAttempts()).isEqualTo(3); assertThat(smtp.submissionCount()).isEqualTo(3);
    }
    @Test void concurrentWorkersDoNotDuplicateSmtpSend() throws Exception {
        Long id = queue("SETTLEMENT_COMPLETED");
        // Match production's platform-thread executor.
        try (var workers = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1); var first = workers.submit(() -> { start.await(); delivery.deliver(id); return true; });
            var second = workers.submit(() -> { start.await(); delivery.deliver(id); return true; }); start.countDown();
            first.get(10, TimeUnit.SECONDS); second.get(10, TimeUnit.SECONDS);
        }
        assertThat(smtp.submissionCount()).as("receiver errors=%s, outbox=%s",smtp.errors(),emails.findById(id).orElseThrow().getLastError()).isEqualTo(1);
        assertThat(emails.findById(id).orElseThrow().getAttempts()).isEqualTo(1);
    }
    @Test void rejectedTaskSurvivesInOutboxAndStaleQueuedMessageIsRecovered() {
        doThrow(new TaskRejectedException("test queue full")).when(executor).execute(any(Runnable.class));
        Long id = queue("SETTLEMENT_ACCOUNT_REQUEST"); assertThat(emails.findById(id).orElseThrow().getStatus()).isEqualTo(OperationEmail.Status.QUEUED);
        delivery.retry(); assertThat(smtp.submissionCount()).isZero();
        jdbc.update("update operation_emails set created_at=? where id=?", LocalDateTime.now().minusMinutes(20), id);
        delivery.retry(); assertThat(smtp.submissionCount()).isEqualTo(1);
        assertThat(emails.findById(id).orElseThrow().getStatus()).isEqualTo(OperationEmail.Status.SENT);
    }
    private Long queue(String purpose) {
        Member member = member();
        return new TransactionTemplate(manager).execute(status -> service.queue(member.getId(), purpose, 123L, "조각보 안내", "테스트 전용 본문").getId());
    }
    private Member member() {
        String name = UUID.randomUUID().toString().substring(0, 18);
        return members.saveAndFlush(Member.createLocal(name + "@example.test", "unused-password-hash", name, "KR", "ko"));
    }
    private void runPending() { pending.forEach(task -> CompletableFuture.runAsync(task).join()); pending.clear(); }
    private static LoopbackSmtpServer startSmtp() { try { return new LoopbackSmtpServer(); } catch (IOException e) { throw new UncheckedIOException(e); } }
}
