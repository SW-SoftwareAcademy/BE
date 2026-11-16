package com.jogakbo.domain.artist.repository;

import com.jogakbo.domain.artist.entity.ArtistArrivalAlert;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface ArtistArrivalAlertRepository extends Repository<ArtistArrivalAlert, Long> {
    boolean existsByMemberIdAndKeywordKey(Long memberId, byte[] keywordKey);

    ArtistArrivalAlert save(ArtistArrivalAlert alert);

    @Query("""
            select count(case when a.notifiedAt is null then a.id else null end) as waitingCount,
                   case when count(case when a.memberId = :memberId then a.id else null end) > 0
                        then true else false end as requested
            from ArtistArrivalAlert a
            where a.keywordKey = :keywordKey
            """)
    Status findStatus(byte[] keywordKey, Long memberId);

    interface Status {
        long getWaitingCount();

        boolean getRequested();
    }
}
