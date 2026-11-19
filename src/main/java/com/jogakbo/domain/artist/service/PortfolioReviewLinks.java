package com.jogakbo.domain.artist.service;

import com.jogakbo.domain.file.exception.FileErrorCode;
import com.jogakbo.global.exception.CustomException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;

@Component
class PortfolioReviewLinks {
    private static final long LIFETIME_SECONDS = 600;
    private static final String MAC_ALGORITHM = "HmacSHA256";
    private final SecretKeySpec key;

    PortfolioReviewLinks(@Value("${app.jwt.secret}") String secret) {
        key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), MAC_ALGORITHM);
    }

    long expiresAt() {
        return Instant.now().getEpochSecond() + LIFETIME_SECONDS;
    }

    String url(Long adminId, Long applicationId, Long fileId, int page, long expires) {
        return ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v1/admin/artist-applications/{applicationId}/portfolio-files/{fileId}")
                .queryParam("page", page)
                .queryParam("expires", expires)
                .queryParam("signature", sign(adminId, applicationId, fileId, page, expires))
                .buildAndExpand(applicationId, fileId).toUriString();
    }

    void requireValid(Long adminId, Long applicationId, Long fileId, int page, long expires, String signature) {
        if (page < 0 || expires <= Instant.now().getEpochSecond() || expires > expiresAt()
                || !MessageDigest.isEqual(sign(adminId, applicationId, fileId, page, expires).getBytes(StandardCharsets.US_ASCII),
                        signature.getBytes(StandardCharsets.US_ASCII))) {
            throw new CustomException(FileErrorCode.FILE_NOT_FOUND);
        }
    }

    private String sign(Long adminId, Long applicationId, Long fileId, int page, long expires) {
        try {
            var mac = Mac.getInstance(MAC_ALGORITHM);
            mac.init(key);
            String resource = "artist-portfolio:" + adminId + ":" + applicationId + ":" + fileId + ":" + page + ":" + expires;
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(resource.getBytes(StandardCharsets.US_ASCII)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("포트폴리오 열람 URL에 서명할 수 없습니다.", exception);
        }
    }
}
