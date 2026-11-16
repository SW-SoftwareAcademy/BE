package com.jogakbo.domain.notification.service;

import com.jogakbo.domain.auth.event.AuthSessionRevoked;
import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.notification.dto.request.PushDeviceRequest;
import com.jogakbo.domain.notification.entity.PushDevice;
import com.jogakbo.domain.notification.repository.PushDeviceRepository;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.GlobalErrorCode;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;

@Service
public class PushDeviceService {
    private static final int MAX_ATTEMPTS = 3;

    private final MemberAccess members;
    private final PushDeviceRepository devices;
    private final SessionService sessions;
    private final TransactionTemplate transaction;

    public PushDeviceService(MemberAccess members, PushDeviceRepository devices, SessionService sessions,
                             PlatformTransactionManager transactionManager) {
        this.members = members;
        this.devices = devices;
        this.sessions = sessions;
        this.transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public void register(Long memberId, String sessionId, PushDeviceRequest request) {
        byte[] deviceId = request.deviceId().getBytes(StandardCharsets.UTF_8);
        byte[] tokenKey = tokenKey(request.pushToken());
        PushDevice.Platform platform = PushDevice.Platform.valueOf(request.platform());

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                transaction.executeWithoutResult(status -> {
                    Member member = members.lockFan(memberId);
                    if (!sessions.isActive(sessionId, memberId, member.getRole().name())) {
                        throw new CustomException(GlobalErrorCode.AUTHENTICATION_REQUIRED);
                    }
                    register(member, sessionId, deviceId, platform, request.pushToken(), tokenKey);
                });
                return;
            } catch (DataIntegrityViolationException | PessimisticLockingFailureException exception) {
                // Requests for a new device or token may race before either row can be locked.
                if (attempt == MAX_ATTEMPTS) {
                    throw new CustomException(GlobalErrorCode.INTERNAL_SERVER_ERROR);
                }
            }
        }
    }

    @EventListener
    public void onSessionRevoked(AuthSessionRevoked event) {
        devices.deleteBySessionId(event.sessionId());
    }

    private void register(Member member, String sessionId, byte[] deviceId, PushDevice.Platform platform,
                          String pushToken, byte[] tokenKey) {
        List<PushDevice> matches = devices.lockByDeviceIdOrTokenKey(deviceId, tokenKey);
        PushDevice device = matches.stream().filter(match -> match.matchesDevice(deviceId)).findFirst().orElse(null);
        PushDevice tokenHolder = matches.stream().filter(match -> !match.matchesDevice(deviceId)).findFirst().orElse(null);

        if (device == null && tokenHolder == null) {
            devices.save(new PushDevice(member, sessionId, deviceId, platform, pushToken, tokenKey));
            return;
        }
        if (device == null) {
            device = tokenHolder;
        } else if (tokenHolder != null) {
            devices.delete(tokenHolder);
            devices.flush();
        }
        device.register(member, sessionId, deviceId, platform, pushToken, tokenKey);
    }

    private byte[] tokenKey(String pushToken) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(pushToken.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
