package com.jogakbo.domain.notification.service;

import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.notification.entity.OperationEmail;
import com.jogakbo.domain.notification.repository.OperationEmailRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.data.domain.PageRequest;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * 커밋된 운영 이메일만 발송한다. 발송 실패는 기록에 남기고 최대 {@link OperationEmail#MAX_ATTEMPTS}회까지 주기적으로 재시도한다.
 * 메일 실패가 이미 완료된 정지·알림 처리를 되돌리거나 다시 실행하지 않는다.
 */
@Slf4j
@Component
class OperationEmailDelivery {
    private final OperationEmailRepository emails;
    private final MemberRepository members;
    private final ObjectProvider<JavaMailSender> mailSender;
    private final TaskExecutor executor;
    private final TransactionTemplate transaction;
    private final String from;

    OperationEmailDelivery(OperationEmailRepository emails, MemberRepository members, ObjectProvider<JavaMailSender> mailSender,
                           @Qualifier("notificationPushExecutor") TaskExecutor executor, PlatformTransactionManager manager,
                           @Value("${app.mail.from:no-reply@jogakbo.com}") String from) {
        this.emails = emails;
        this.members = members;
        this.mailSender = mailSender;
        this.executor = executor;
        this.from = from;
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @TransactionalEventListener
    public void afterCommit(OperationEmailService.Queued event) {
        try {
            executor.execute(() -> deliver(event.emailId()));
        } catch (TaskRejectedException exception) {
            log.warn("운영 이메일 발송 작업을 접수하지 못했습니다. 기록 ID {}", event.emailId());
        }
    }

    @Scheduled(initialDelayString = "${app.operation-mail.retry-delay-ms:600000}",
            fixedDelayString = "${app.operation-mail.retry-delay-ms:600000}")
    public void retry() {
        try {
            var ids = transaction.execute(status -> emails.findRetryable(OperationEmail.MAX_ATTEMPTS,
                    LocalDateTime.now().minusMinutes(5), PageRequest.of(0, 50)));
            if (ids != null) ids.forEach(this::deliver);
        } catch (RuntimeException exception) {
            log.warn("운영 이메일 재시도 대상 조회 실패");
        }
    }

    void deliver(Long emailId) {
        try {
            transaction.executeWithoutResult(status -> {
                OperationEmail email = emails.findLockedById(emailId).orElse(null);
                if (email == null || !email.sendable()) return;
                var member = members.findById(email.getMemberId()).orElse(null);
                JavaMailSender sender = mailSender.getIfAvailable();
                if (member == null || sender == null) {
                    email.failed(member == null ? "MEMBER_NOT_FOUND" : "MAIL_SENDER_UNAVAILABLE");
                    return;
                }
                try {
                    sender.send(message -> {
                        MimeMessageHelper helper = new MimeMessageHelper(message, false, UTF_8.name());
                        helper.setFrom(from, "조각보");
                        helper.setTo(member.getEmail());
                        helper.setSubject(email.getSubject());
                        helper.setText(email.getBody(), false);
                    });
                    email.sent(LocalDateTime.now());
                } catch (RuntimeException exception) {
                    email.failed(exception.getClass().getSimpleName());
                    log.warn("운영 이메일 발송 실패, 기록 ID {}", emailId);
                }
            });
        } catch (RuntimeException exception) {
            log.warn("운영 이메일 발송 기록 갱신 실패, 기록 ID {}", emailId);
        }
    }
}
