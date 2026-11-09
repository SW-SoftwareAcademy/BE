package com.jogakbo.domain.auth.google;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.global.exception.CustomException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.List;

@Component
public class GoogleIdTokenVerifierAdapter implements GoogleTokenVerifier {

    private final String clientId;
    private final GoogleIdTokenVerifier verifier;

    public GoogleIdTokenVerifierAdapter(
            @Value("${app.google.client-id:}") String clientId
    ) {
        this.clientId = clientId;
        this.verifier = new GoogleIdTokenVerifier.Builder(
                new NetHttpTransport(),
                GsonFactory.getDefaultInstance()
        )
                .setAudience(clientId.isBlank() ? List.of() : List.of(clientId))
                .build();
    }

    @Override
    public GoogleTokenPayload verify(String credential) {
        if (clientId.isBlank()) {
            throw new CustomException(AuthErrorCode.GOOGLE_LOGIN_NOT_CONFIGURED);
        }

        try {
            GoogleIdToken idToken = verifier.verify(credential);
            if (idToken == null) {
                throw new CustomException(AuthErrorCode.INVALID_GOOGLE_TOKEN);
            }

            GoogleIdToken.Payload payload = idToken.getPayload();
            return new GoogleTokenPayload(
                    payload.getSubject(),
                    payload.getEmail(),
                    Boolean.TRUE.equals(payload.getEmailVerified()),
                    (String) payload.get("name"),
                    (String) payload.get("picture"),
                    (String) payload.get("locale")
            );
        } catch (GeneralSecurityException | IOException | IllegalArgumentException exception) {
            throw new CustomException(AuthErrorCode.INVALID_GOOGLE_TOKEN);
        }
    }
}
