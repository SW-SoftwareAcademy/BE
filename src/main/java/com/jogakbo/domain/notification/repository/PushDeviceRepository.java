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
            where d.deviceId = :deviceId or d.tokenKey = :tokenKey
            order by d.id
            """)
    List<PushDevice> lockByDeviceIdOrTokenKey(byte[] deviceId, byte[] tokenKey);

    @Modifying
    @Query("delete from PushDevice d where d.sessionId = :sessionId")
    void deleteBySessionId(String sessionId);

    @Query("select d.id from PushDevice d where d.member.id = :memberId and d.sessionId is not null")
    List<Long> findRegisteredDeviceIds(Long memberId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from PushDevice d where d.id = :deviceId and d.member.id = :memberId and d.sessionId is not null")
    Optional<PushDevice> lockRegisteredDevice(Long deviceId, Long memberId);
}
