package com.jogakbo.domain.auth.mail;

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
    private final URI linkBaseUri;

    public SmtpPasswordResetSender(JavaMailSender sender, @Value("${app.mail.from}") String from,
                                   @Value("${app.auth.password-reset-link-base-url:}") String linkBaseUrl) {
        this.sender = sender;
        this.from = from;
        try {
            URI base = URI.create(linkBaseUrl);
            if (!"https".equalsIgnoreCase(base.getScheme()) || base.getHost() == null
                    || base.getUserInfo() != null || base.getRawQuery() != null || base.getRawFragment() != null) {
                throw new IllegalArgumentException("PASSWORD_RESET_LINK_BASE_URL은 쿼리·프래그먼트·사용자 정보가 없는 HTTPS 주소여야 합니다.");
            }
            this.linkBaseUri = base;
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new IllegalArgumentException("PASSWORD_RESET_LINK_BASE_URL 설정이 올바르지 않습니다.", exception);
        }
    }

    @Override
    public void send(String email, String token) {
        String url = UriComponentsBuilder.fromUri(linkBaseUri).queryParam("token", token).build().encode().toUriString();
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("[JOGAKBO] 비밀번호 재설정");
        message.setText("아래 링크에서 새 비밀번호를 설정해 주세요. 링크는 30분 동안 한 번 사용할 수 있습니다.\n\n" + url);
        sender.send(message);
    }
}
