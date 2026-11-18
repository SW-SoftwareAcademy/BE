package com.jogakbo.domain.auth.mail;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;
import java.net.URI;

@Component
public class SmtpPasswordResetSender implements PasswordResetSender {
    private final AuthMailSender sender;
    private final URI linkBaseUri;

    public SmtpPasswordResetSender(AuthMailSender sender,
                                   @Value("${app.auth.password-reset-link-base-url:}") String linkBaseUrl) {
        this.sender = sender;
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
        sender.sendPasswordReset(email, url);
    }
}
