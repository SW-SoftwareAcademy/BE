package com.jogakbo.domain.auth.google;

public interface GoogleTokenVerifier {

    GoogleTokenPayload verify(String credential);
}
