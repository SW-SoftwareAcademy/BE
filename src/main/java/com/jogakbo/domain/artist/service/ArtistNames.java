package com.jogakbo.domain.artist.service;

import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.domain.auth.service.SignupNames;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
@RequiredArgsConstructor
public class ArtistNames {
    private final MemberRepository members;
    private final ArtistRepository artists;

    public void requireAvailable(String name, Long memberId) {
        if (isTaken(name, memberId)) {
            throw new CustomException(AuthErrorCode.ARTIST_NAME_ALREADY_EXISTS);
        }
    }

    public boolean isTaken(String name, Long memberId) {
        return members.existsByMemberTypeAndNameKeyAndIdNot(MemberType.ARTIST, SignupNames.key(name), memberId)
                || artists.existsByArtistNameIgnoreCaseAndMemberIdNot(name, memberId);
    }

    public boolean isTaken(String name) {
        return members.existsByMemberTypeAndNameKey(MemberType.ARTIST, SignupNames.key(name))
                || artists.existsByArtistNameIgnoreCase(name);
    }

    public Artist saveProfile(Artist artist) {
        try {
            return artists.saveAndFlush(artist);
        } catch (DataIntegrityViolationException exception) {
            String message = exception.getMostSpecificCause().getMessage();
            if (message != null) {
                String detail = message.toLowerCase(Locale.ROOT);
                if (detail.contains("uk_artists_artist_name") || detail.contains("uk_members_type_name")) {
                    throw new CustomException(AuthErrorCode.ARTIST_NAME_ALREADY_EXISTS);
                }
            }
            throw exception;
        }
    }
}
