package com.jogakbo.domain.auth.service;

import com.jogakbo.domain.auth.entity.RejoinRestriction;
import com.jogakbo.domain.auth.repository.RejoinRestrictionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Locale;

@Service
public class RejoinRestrictionService {
    private final RejoinRestrictionRepository repository;
    private final byte[] key;

    public RejoinRestrictionService(RejoinRestrictionRepository repository,
                                    @Value("${app.rejoin.hmac-secret}") String secret) {
        if (secret.length() < 32) throw new IllegalArgumentException("REJOIN_HMAC_SECRET은 32자 이상이어야 합니다.");
        this.repository = repository;
        this.key = secret.getBytes(StandardCharsets.UTF_8);
    }

    @Transactional(readOnly = true)
    public boolean isRestricted(String email, String googleSubject) {
        LocalDateTime now = LocalDateTime.now();
        return active("EMAIL", normalizeEmail(email), now)
                || (googleSubject != null && active("GOOGLE", googleSubject, now));
    }

    // The member withdrawal domain must invoke this in its own withdrawal transaction.
    @Transactional
    public void restrictAfterWithdrawal(String email, String googleSubject, LocalDateTime withdrawnAt) {
        repository.save(RejoinRestriction.create(fingerprint("EMAIL", normalizeEmail(email)), withdrawnAt));
        if (googleSubject != null) {
            repository.save(RejoinRestriction.create(fingerprint("GOOGLE", googleSubject), withdrawnAt));
        }
    }

    private boolean active(String provider, String value, LocalDateTime now) {
        return repository.findById(fingerprint(provider, value))
                .filter(r -> r.getRestrictedUntil().isAfter(now)).isPresent();
    }

    private String normalizeEmail(String email) { return email.trim().toLowerCase(Locale.ROOT); }

    private String fingerprint(String provider, String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((provider + ":" + value).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        }
    }
}

