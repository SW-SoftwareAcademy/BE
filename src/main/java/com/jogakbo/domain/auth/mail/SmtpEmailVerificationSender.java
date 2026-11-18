package com.jogakbo.domain.auth.mail;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SmtpEmailVerificationSender implements EmailVerificationSender {

    private final AuthMailSender mailSender;

    @Override
    public void send(String email, String code) {
        mailSender.sendVerificationCode(email, code);
    }
}
