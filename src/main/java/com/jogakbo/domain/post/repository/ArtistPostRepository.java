package com.jogakbo.domain.post.repository;

import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.post.entity.ArtistPost;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.Optional;

public interface ArtistPostRepository extends Repository<ArtistPost, Long> {
    String PUBLIC_POST = """
            from ArtistPost p join Artist a on a.id = p.artistId join a.member m
            where
            """ + ArtistRepository.PUBLIC_ARTIST_OWNER;

    ArtistPost save(ArtistPost post);
    Optional<ArtistPost> findByIdAndArtistId(Long id, Long artistId);

    Page<ArtistPost> findAllByArtistIdOrderByCreatedAtDescIdDesc(Long artistId, Pageable page);

    @Query("select p " + PUBLIC_POST + " and p.id = :id")
    Optional<ArtistPost> findPublicById(Long id);
}
