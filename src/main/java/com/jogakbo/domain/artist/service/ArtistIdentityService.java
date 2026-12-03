package com.jogakbo.domain.artist.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.artist.entity.ArtistIdentityVerification;
import com.jogakbo.domain.artist.exception.ArtistIdentityErrorCode;
import com.jogakbo.domain.artist.repository.ArtistIdentityVerificationRepository;
import com.jogakbo.domain.project.service.ProjectStudioAccess;
import com.jogakbo.domain.settlement.service.PayoutAccountCipher;
import com.jogakbo.global.exception.CustomException;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
public class ArtistIdentityService {
    private static final String SCOPE = "artist-legal-name";
    private static final int REQUEST_HOURS = 1;
    private static final int NAME_LIMIT = 100;

    private final ProjectStudioAccess access;
    private final ArtistIdentityVerificationRepository records;
    private final PortOneIdentityClient portOne;
    private final PayoutAccountCipher cipher;
    private final TransactionTemplate transaction;

    public ArtistIdentityService(ProjectStudioAccess access, ArtistIdentityVerificationRepository records,
                                 PortOneIdentityClient portOne, PayoutAccountCipher cipher,
                                 PlatformTransactionManager transactionManager) {
        this.access = access;
        this.records = records;
        this.portOne = portOne;
        this.cipher = cipher;
        this.transaction = new TransactionTemplate(transactionManager);
        this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @Transactional(readOnly = true)
    public Status status(Long memberId) {
        access.artist(memberId, false);
        return status(records.findByMemberId(memberId).orElse(null), now());
    }

    /** 만료되지 않은 요청이 있으면 같은 거래 ID를 다시 준다. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Request start(Long memberId) {
        access.artist(memberId, true);
        requireAvailable();
        var now = now();
        var record = records.findByMemberId(memberId).orElseGet(() -> new ArtistIdentityVerification(memberId));
        if (!record.hasOpenRequest(now)) {
            // KCP는 영문·숫자 40자 이하만 받는다.
            record.request("iv" + UUID.randomUUID().toString().replace("-", ""), now.plusHours(REQUEST_HOURS));
            records.save(record);
        }
        return new Request(record.getPendingId(), portOne.storeId(), portOne.channelKey(), record.getPendingExpiresAt());
    }

    /** 앱이 보낸 성명은 받지 않는다. 포트원 서버 조회 결과만 저장하며, 외부 호출은 트랜잭션 밖에서 한다. */
    public Status complete(Long memberId, String verificationId) {
        Status done = transaction.execute(tx -> {
            access.artist(memberId, true);
            var record = owned(memberId, verificationId);
            if (verificationId.equals(record.getVerifiedId())) {
                return status(record, now());
            }
            requireAvailable();
            return record.hasOpenRequest(now()) ? null : expire(record);
        });
        if (done != null) {
            return requireVerified(done, verificationId);
        }

        JsonNode result = portOne.lookup(verificationId)
                .orElseThrow(() -> new CustomException(ArtistIdentityErrorCode.NOT_COMPLETED));
        String state = result.path("status").asText();
        if ("READY".equals(state)) {
            throw new CustomException(ArtistIdentityErrorCode.NOT_COMPLETED);
        }
        boolean failed = "FAILED".equals(state);
        String name = result.path("verifiedCustomer").path("name").asText("").strip();
        if (!failed && (!"VERIFIED".equals(state) || !verificationId.equals(result.path("id").asText())
                || !portOne.accepts(result.path("channel")) || name.isEmpty() || name.length() > NAME_LIMIT)) {
            throw new CustomException(ArtistIdentityErrorCode.REJECTED);
        }

        Status applied = transaction.execute(tx -> {
            access.artist(memberId, true);
            var record = owned(memberId, verificationId);
            if (verificationId.equals(record.getVerifiedId())) {
                return status(record, now());
            }
            if (failed) {
                return expire(record);
            }
            var encrypted = cipher.encrypt(SCOPE, memberId, name);
            record.verify(encrypted.ciphertext(), encrypted.iv(), encrypted.keyId(), now());
            return status(record, now());
        });
        return requireVerified(applied, verificationId);
    }

    private ArtistIdentityVerification owned(Long memberId, String verificationId) {
        return records.findByMemberId(memberId)
                .filter(record -> verificationId.equals(record.getPendingId()) || verificationId.equals(record.getVerifiedId()))
                .orElseThrow(() -> new CustomException(ArtistIdentityErrorCode.NOT_FOUND));
    }

    /** 만료·실패한 요청을 지운 상태를 돌려준다. 지움이 커밋되도록 예외는 트랜잭션 밖에서 던진다. */
    private Status expire(ArtistIdentityVerification record) {
        record.clearRequest();
        return status(record, now());
    }

    private Status requireVerified(Status status, String verificationId) {
        if (!verificationId.equals(status.verificationId())) {
            throw new CustomException(ArtistIdentityErrorCode.FAILED);
        }
        return status;
    }

    private Status status(ArtistIdentityVerification record, LocalDateTime now) {
        boolean available = available();
        if (record == null) {
            return new Status(available, false, null, null, null, null);
        }
        String name = record.getVerifiedId() == null ? null : cipher.decrypt(SCOPE, record.getMemberId(),
                new PayoutAccountCipher.Encrypted(record.getNameCiphertext(), record.getNameIv(), record.getEncryptionKeyId()));
        return new Status(available, name != null, name, record.getVerifiedAt(), record.getVerifiedId(),
                record.hasOpenRequest(now) ? record.getPendingId() : null);
    }

    private boolean available() {
        return portOne.configured() && cipher.available();
    }

    private void requireAvailable() {
        if (!available()) {
            throw new CustomException(ArtistIdentityErrorCode.UNAVAILABLE);
        }
    }

    private static LocalDateTime now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
    }

    @Schema(name = "ArtistIdentityStatus")
    public record Status(
            @Schema(description = "서버에 본인확인 설정이 갖춰졌는지. false면 시작할 수 없습니다.") boolean available,
            boolean verified,
            @Schema(description = "본인확인으로 확인한 성명. 본인에게만 반환합니다.", nullable = true) String verifiedName,
            @Schema(nullable = true) LocalDateTime verifiedAt,
            @Schema(description = "성공한 본인확인 거래 ID", nullable = true) String verificationId,
            @Schema(description = "완료 확인을 기다리는 거래 ID", nullable = true) String pendingVerificationId) {}

    @Schema(name = "ArtistIdentityRequest")
    public record Request(String identityVerificationId, String storeId, String channelKey, LocalDateTime expiresAt) {}
}
