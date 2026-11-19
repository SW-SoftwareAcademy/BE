package com.jogakbo.domain.artist.repository;

import com.jogakbo.domain.artist.entity.ArtistRequest;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ArtistRequestRepository extends JpaRepository<ArtistRequest, Long> {
    String APPLICATION_SEARCH = """
            from ArtistRequest r, Member m
            where r.memberId = m.id and r.type = APPLICATION
                and (:keyword = '' or locate(:keyword, lower(r.artistName)) > 0 or locate(:keyword, lower(m.email)) > 0)
            """;

    boolean existsByMemberIdAndTypeAndStatus(Long memberId, ArtistRequest.Type type, ArtistRequest.Status status);

    Optional<ArtistRequest> findFirstByMemberIdAndTypeOrderByIdDesc(Long memberId, ArtistRequest.Type type);
    Optional<ArtistRequest> findFirstByMemberIdAndTypeAndStatusOrderByIdDesc(
            Long memberId, ArtistRequest.Type type, ArtistRequest.Status status);

    Optional<ArtistRequest> findFirstByMemberIdAndTypeAndStatusAndReviewedAtIsNotNullOrderByReviewedAtDescIdDesc(
            Long memberId, ArtistRequest.Type type, ArtistRequest.Status status);

    Optional<ArtistRequest> findByIdAndType(Long id, ArtistRequest.Type type);

    @Query("select r.memberId from ArtistRequest r where r.id = :id and r.type = :type")
    Optional<Long> findTargetMemberId(Long id, ArtistRequest.Type type);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ArtistRequest r where r.id = :id and r.type = :type")
    Optional<ArtistRequest> findLockedByIdAndType(Long id, ArtistRequest.Type type);

    @Query("select r " + APPLICATION_SEARCH + " and r.status = :status order by r.createdAt asc, r.id asc")
    Page<ArtistRequest> searchApplications(ArtistRequest.Status status, String keyword, Pageable pageable);

    @Query("select r.status as status, count(r) as total " + APPLICATION_SEARCH + " group by r.status")
    List<StatusCount> countApplications(String keyword);

    interface StatusCount {
        ArtistRequest.Status getStatus();
        long getTotal();
    }
}
