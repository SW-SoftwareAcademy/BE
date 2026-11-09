package com.jogakbo.domain.auth.mail;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SmtpEmailVerificationSender implements EmailVerificationSender {

    private final JavaMailSender mailSender;

    @Value("${app.mail.from:no-reply@jogakbo.com}")
    private String from;

    @Override
    public void send(String email, String code) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("[JOGAKBO] 이메일 인증번호");
        message.setText("JOGAKBO 이메일 인증번호는 " + code + "입니다. 3분 안에 입력해 주세요.");
        mailSender.send(message);
    }
}
