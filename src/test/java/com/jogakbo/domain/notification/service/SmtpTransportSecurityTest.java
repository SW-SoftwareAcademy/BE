package com.jogakbo.domain.notification.service;

import com.jogakbo.support.LoopbackSmtpServer;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import java.time.*;
import static org.assertj.core.api.Assertions.*;

class SmtpTransportSecurityTest {
    @Test void requiredStarttlsRefusesPlaintextDowngrade() throws Exception {
        try (var smtp = new LoopbackSmtpServer()) {
            var mail = sender(smtp.port());
            mail.getJavaMailProperties().setProperty("mail.smtp.starttls.enable", "true");
            mail.getJavaMailProperties().setProperty("mail.smtp.starttls.required", "true");
            assertThatThrownBy(mail::testConnection).hasMessageContaining("STARTTLS");
            assertThat(smtp.authenticationCount()).isZero(); assertThat(smtp.submissionCount()).isZero();
        }
    }
    @Test void wrongCredentialsNeverSubmitMessage() throws Exception {
        try (var smtp = new LoopbackSmtpServer()) {
            var mail = sender(smtp.port()); mail.setPassword("wrong-test-password");
            assertThatThrownBy(mail::testConnection).isInstanceOf(jakarta.mail.AuthenticationFailedException.class);
            assertThat(smtp.authenticationCount()).isZero(); assertThat(smtp.submissionCount()).isZero();
        }
    }
    @Test void unresponsiveSmtpGreetingHonorsReadTimeout() throws Exception {
        try (var smtp = new LoopbackSmtpServer()) {
            smtp.delayGreeting(1500); var mail = sender(smtp.port());
            mail.getJavaMailProperties().setProperty("mail.smtp.timeout", "200");
            long start = System.nanoTime();
            assertThatThrownBy(mail::testConnection).isInstanceOf(jakarta.mail.MessagingException.class);
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(1));
        }
    }
    private JavaMailSenderImpl sender(int port) {
        var mail = new JavaMailSenderImpl(); mail.setHost("127.0.0.1"); mail.setPort(port);
        mail.setUsername("smtp-test-user"); mail.setPassword("smtp-test-password");
        mail.getJavaMailProperties().setProperty("mail.smtp.auth", "true");
        mail.getJavaMailProperties().setProperty("mail.smtp.localhost", "jogakbo-test.local");
        mail.getJavaMailProperties().setProperty("mail.from", "sender@example.test");
        mail.getJavaMailProperties().setProperty("mail.smtp.connectiontimeout", "1000");
        mail.getJavaMailProperties().setProperty("mail.smtp.timeout", "1000");
        mail.getJavaMailProperties().setProperty("mail.smtp.writetimeout", "1000");
        return mail;
    }
}
