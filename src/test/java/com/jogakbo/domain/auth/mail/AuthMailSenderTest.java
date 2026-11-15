package com.jogakbo.domain.auth.mail;

import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessagePreparator;

import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthMailSenderTest {

    @Test
    void sendsVerificationCodeInPlainTextAndHtml() throws Exception {
        JavaMailSender mail = mock(JavaMailSender.class);
        var sender = new SmtpEmailVerificationSender(new AuthMailSender(mail, "sender@example.com"));
        sender.send("user@example.com", "012345");

        MimeMessage message = preparedMessage(mail);
        MimeMultipart alternatives = alternatives(message);
        assertThat(message.getSubject()).isEqualTo("[JOGAKBO] 이메일 인증번호");
        assertThat(((InternetAddress) message.getFrom()[0]).getPersonal()).isEqualTo("조각보");
        assertThat(alternatives.getBodyPart(0).getContent().toString()).contains("012345", "3분");
        assertThat(alternatives.getBodyPart(1).getContent().toString())
                .contains("012345", "3분", "이메일을 인증해 주세요", "src=\"cid:jogakbo-logo\"");
    }

    @Test
    void sendsConfiguredHttpsAppLinkInPlainTextAndAsButton() throws Exception {
        JavaMailSender mail = mock(JavaMailSender.class);
        var sender = new SmtpPasswordResetSender(new AuthMailSender(mail, "sender@example.com"), "https://test.example.com/reset");
        sender.send("user@example.com", "one-time-token");

        MimeMessage message = preparedMessage(mail);
        MimeMultipart alternatives = alternatives(message);
        String url = "https://test.example.com/reset?token=one-time-token";
        assertThat(message.getAllRecipients()).containsExactly(new InternetAddress("user@example.com"));
        assertThat(message.getSubject()).isEqualTo("[JOGAKBO] 비밀번호 재설정");
        assertThat(alternatives.getBodyPart(0).getContent().toString()).contains(url, "30분");
        assertThat(alternatives.getBodyPart(1).getContent().toString())
                .contains("href=\"" + url + "\"", ">비밀번호 재설정</a>", "30분")
                .doesNotContain(">" + url + "<");
    }

    @Test
    void refusesMissingOrAmbiguousLinkConfiguration() {
        JavaMailSender mail = mock(JavaMailSender.class);
        var authMail = new AuthMailSender(mail, "sender@example.com");
        for (String url : List.of("", "http://test.example.com/reset", "https://test.example.com/reset?token=old",
                "https://test.example.com/reset#old", "https://user@test.example.com/reset")) {
            assertThatThrownBy(() -> new SmtpPasswordResetSender(authMail, url))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        verifyNoInteractions(mail);
    }

    private MimeMessage preparedMessage(JavaMailSender mail) throws Exception {
        ArgumentCaptor<MimeMessagePreparator> preparator = ArgumentCaptor.forClass(MimeMessagePreparator.class);
        verify(mail).send(preparator.capture());
        MimeMessage message = new MimeMessage(Session.getInstance(new Properties()));
        preparator.getValue().prepare(message);
        message.saveChanges();
        return message;
    }

    private MimeMultipart alternatives(MimeMessage message) throws Exception {
        MimeMultipart root = (MimeMultipart) message.getContent();
        assertThat(root.getBodyPart(0).isMimeType("multipart/related")).isTrue();
        MimeMultipart related = (MimeMultipart) root.getBodyPart(0).getContent();
        assertThat(related.getBodyPart(0).isMimeType("multipart/alternative")).isTrue();
        assertThat(related.getBodyPart(1).isMimeType("image/png")).isTrue();
        assertThat(related.getBodyPart(1).getHeader("Content-ID")).containsExactly("<jogakbo-logo>");
        MimeMultipart alternatives = (MimeMultipart) related.getBodyPart(0).getContent();
        assertThat(alternatives.getBodyPart(0).isMimeType("text/plain")).isTrue();
        assertThat(alternatives.getBodyPart(1).isMimeType("text/html")).isTrue();
        return alternatives;
    }
}
