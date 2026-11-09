package com.jogakbo.domain.auth.mail;

import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.global.exception.CustomException;
import org.junit.jupiter.api.Test;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.mockito.ArgumentCaptor;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SmtpPasswordResetSenderTest {
    @Test
    void sendsConfiguredHttpsAppLink() {
        JavaMailSender mail = mock(JavaMailSender.class);
        new SmtpPasswordResetSender(mail, "sender@example.com", "https://test.example.com/reset")
                .send("user@example.com", "one-time-token");
        ArgumentCaptor<SimpleMailMessage> message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(message.capture());
        assertThat(message.getValue().getTo()).containsExactly("user@example.com");
        assertThat(message.getValue().getText()).contains("https://test.example.com/reset?token=one-time-token");
    }

    @Test
    void refusesMissingOrAmbiguousLinkConfiguration() {
        JavaMailSender mail = mock(JavaMailSender.class);
        for (String url : java.util.List.of("", "http://test.example.com/reset", "https://test.example.com/reset?token=old",
                "https://test.example.com/reset#old", "https://user@test.example.com/reset")) {
            assertThatThrownBy(() -> new SmtpPasswordResetSender(mail, "sender@example.com", url).send("user@example.com", "token"))
                    .isInstanceOf(CustomException.class).extracting(e -> ((CustomException) e).getErrorCode())
                    .isEqualTo(AuthErrorCode.PASSWORD_RESET_SEND_FAILED);
        }
        verifyNoInteractions(mail);
    }
}
