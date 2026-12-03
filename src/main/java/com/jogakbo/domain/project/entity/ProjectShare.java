package com.jogakbo.domain.project.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "project_shares", uniqueConstraints = @UniqueConstraint(name = "uk_project_share_request",
        columnNames = {"project_id", "member_id", "request_key"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProjectShare {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false) private Long projectId;
    @Column(nullable = false) private Long memberId;
    @Column(nullable = false, length = 100) private String requestKey;
    @CreationTimestamp @Column(nullable = false, updatable = false) private LocalDateTime createdAt;

    public ProjectShare(Long projectId, Long memberId, String requestKey) {
        this.projectId = projectId;
        this.memberId = memberId;
        this.requestKey = requestKey;
    }
}
