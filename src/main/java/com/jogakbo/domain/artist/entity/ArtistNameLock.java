package com.jogakbo.domain.artist.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "artist_name_locks")
public class ArtistNameLock {
    @Id
    @Column(length = 30)
    private String nameKey;
}
