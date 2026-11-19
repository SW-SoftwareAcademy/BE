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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Component
@RequiredArgsConstructor
public class ArtistNames {
    private final MemberRepository members;
    private final ArtistRepository artists;
    private final JdbcTemplate jdbc;

    @Transactional(propagation = Propagation.MANDATORY)
    public void lockAndRequireAvailable(String name, Long memberId) {
        // The upsert holds the same row until either of the two owning tables is committed.
        jdbc.update("""
                INSERT INTO artist_name_locks (name_key) VALUES (?)
                ON DUPLICATE KEY UPDATE name_key = name_key
                """, SignupNames.key(name));
        if (memberId == null) {
            if (isTaken(name)) throw new CustomException(AuthErrorCode.ARTIST_NAME_ALREADY_EXISTS);
        } else {
            requireAvailable(name, memberId);
        }
    }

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
