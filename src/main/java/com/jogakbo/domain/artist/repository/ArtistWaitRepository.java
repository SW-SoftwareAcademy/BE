package com.jogakbo.domain.artist.repository;

import com.jogakbo.domain.artist.entity.ArtistWaitRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.Optional;

public interface ArtistWaitRepository extends JpaRepository<ArtistWaitRequest,Long> {
    Optional<ArtistWaitRequest> findByMemberIdAndNameKey(Long memberId,String nameKey);
    @Query("select count(w) from ArtistWaitRequest w, Member m where w.nameKey=:key and w.memberId=m.id and m.role=USER and m.status=ACTIVE")
    long countActive(String key);
}
