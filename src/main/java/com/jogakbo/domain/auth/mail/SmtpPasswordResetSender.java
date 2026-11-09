package com.jogakbo.domain.auth.mail;

import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.global.exception.CustomException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;
import java.net.URI;

@Component
public class SmtpPasswordResetSender implements PasswordResetSender {
    private final JavaMailSender sender;
    private final String from;
    private final String linkBaseUrl;

    public SmtpPasswordResetSender(JavaMailSender sender, @Value("${app.mail.from}") String from,
                                   @Value("${app.auth.password-reset-link-base-url:}") String linkBaseUrl) {
        this.sender = sender;
        this.from = from;
        this.linkBaseUrl = linkBaseUrl;
    }

    @Override
    public void send(String email, String token) {
        URI base;
        try {
            base = URI.create(linkBaseUrl);
            if (!"https".equalsIgnoreCase(base.getScheme()) || base.getHost() == null
                    || base.getUserInfo() != null || base.getRawQuery() != null || base.getRawFragment() != null) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException exception) {
            throw new CustomException(AuthErrorCode.PASSWORD_RESET_SEND_FAILED);
        }
        String url = UriComponentsBuilder.fromUri(base).queryParam("token", token).build().encode().toUriString();
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("[JOGAKBO] 비밀번호 재설정");
        message.setText("아래 링크에서 새 비밀번호를 설정해 주세요. 링크는 30분 동안 한 번 사용할 수 있습니다.\n\n" + url);
        sender.send(message);
    }
}

