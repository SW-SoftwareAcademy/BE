package com.jogakbo.domain.auth.google;

public record GoogleTokenPayload(
        String subject,
        String email,
        boolean emailVerified,
        String name,
        String pictureUrl,
        String locale
) {
}
