package com.jogakbo.domain.ranking.repository;

import com.jogakbo.domain.ranking.entity.RankingMode;
import com.jogakbo.domain.ranking.entity.RankingSnapshot;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.Optional;

public interface RankingSnapshotRepository extends Repository<RankingSnapshot, RankingMode> {
    Optional<RankingSnapshot> findById(RankingMode mode);

    // The first refresh of each window wins. Do not advance the key until both snapshots have been copied.
    @Modifying(clearAutomatically = true)
    @Query(value = """
            insert into ranking_snapshots (ranking_mode, window_key, current_rankings)
            values (:mode, :windowKey, :rankings)
            on duplicate key update
                previous_rankings = case when window_key < :windowKey then current_rankings else previous_rankings end,
                current_rankings = case when window_key < :windowKey then :rankings else current_rankings end,
                window_key = greatest(window_key, :windowKey)
            """, nativeQuery = true)
    void storeIfNewer(String mode, long windowKey, String rankings);
}
