package com.jogakbo.domain.notification.service;

import com.jogakbo.domain.notification.entity.OperationEmail;
import com.jogakbo.domain.notification.repository.OperationEmailRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/** 운영 조치와 같은 트랜잭션에 이메일 발송 기록을 남기고, 커밋 뒤 발송을 요청한다. */
@Service
@RequiredArgsConstructor
public class OperationEmailService {
    private final OperationEmailRepository emails;
    private final ApplicationEventPublisher events;

    @Transactional(propagation = Propagation.MANDATORY)
    public OperationEmail queue(Long memberId, String purpose, Long sourceId, String subject, String body) {
        OperationEmail email = emails.save(new OperationEmail(memberId, purpose, sourceId, subject, body, LocalDateTime.now()));
        events.publishEvent(new Queued(email.getId()));
        return email;
    }

    record Queued(Long emailId) {}
}
