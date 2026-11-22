package com.jogakbo.domain.project.service;

import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.exception.ArtistApplicationErrorCode;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ProjectStudioAccess {
    private final MemberAccess members;
    private final ArtistRepository artists;
    private final ProjectRepository projects;

    public Artist artist(Long memberId, boolean write) {
        var member = write ? members.lockUser(memberId) : members.findUser(memberId);
        if (member.getArtistStatus() != ArtistStatus.APPROVED) throw artistRequired();
        return artists.findByMemberId(memberId).orElseThrow(ProjectStudioAccess::artistRequired);
    }

    public Project lockOwned(Long projectId, Long artistId) {
        return projects.findLockedByIdAndArtistId(projectId, artistId).orElseThrow(ProjectStudioAccess::notFound);
    }

    static CustomException notFound() {
        return new CustomException(ProjectErrorCode.STUDIO_PROJECT_NOT_FOUND);
    }

    private static CustomException artistRequired() {
        return new CustomException(ArtistApplicationErrorCode.APPROVED_ARTIST_REQUIRED);
    }
}
