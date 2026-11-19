package com.jogakbo.domain.post.repository;

import com.jogakbo.domain.post.entity.ArtistPost;
import org.springframework.data.repository.Repository;

public interface ArtistPostRepository extends Repository<ArtistPost, Long> {
    ArtistPost save(ArtistPost post);
}
