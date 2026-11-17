package com.jogakbo.domain.notification.repository;

import com.jogakbo.domain.notification.entity.PushDevice;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface PushDeviceRepository extends JpaRepository<PushDevice, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select d from PushDevice d
            where d.sessionId = :sessionId or d.tokenKey = :tokenKey
            order by d.id
            """)
    List<PushDevice> lockBySessionIdOrTokenKey(String sessionId, byte[] tokenKey);

    @Modifying
    @Query("delete from PushDevice d where d.sessionId = :sessionId")
    void deleteBySessionId(String sessionId);

    @Query("select d.id from PushDevice d where d.member.id = :memberId and d.sessionId is not null")
    List<Long> findRegisteredDeviceIds(Long memberId);

    @Query("""
            select d.sessionId as sessionId, d.pushToken as pushToken, d.tokenKey as tokenKey
            from PushDevice d where d.id = :deviceId and d.member.id = :memberId and d.sessionId is not null
            """)
    Optional<DeliveryRegistration> findRegisteredDevice(Long deviceId, Long memberId);

    @Modifying
    @Query("""
            delete from PushDevice d where d.id = :deviceId and d.member.id = :memberId
            and d.sessionId = :sessionId and d.tokenKey = :tokenKey
            """)
    void deleteIfRegistrationMatches(Long deviceId, Long memberId, String sessionId, byte[] tokenKey);

    interface DeliveryRegistration {
        String getSessionId();

        String getPushToken();

        byte[] getTokenKey();
    }
}
