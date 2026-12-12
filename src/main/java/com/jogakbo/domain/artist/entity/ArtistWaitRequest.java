package com.jogakbo.domain.artist.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Entity @Getter @NoArgsConstructor(access=AccessLevel.PROTECTED)
@Table(name="artist_wait_requests",uniqueConstraints=@UniqueConstraint(name="uk_artist_wait_member_name",columnNames={"member_id","name_key"}),
        indexes=@Index(name="ix_artist_wait_name",columnList="name_key"))
public class ArtistWaitRequest {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(nullable=false,name="member_id") private Long memberId;
    @Column(nullable=false,length=64,name="name_key") private String nameKey;
    @Column(nullable=false,length=100) private String name;
    @Column(nullable=false) private LocalDateTime createdAt;

    public ArtistWaitRequest(Long memberId,String nameKey,String name) {
        this.memberId=memberId;this.nameKey=nameKey;this.name=name;createdAt=LocalDateTime.now();
    }
}
