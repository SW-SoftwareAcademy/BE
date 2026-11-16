package com.jogakbo.domain.artist.service;

import com.jogakbo.domain.artist.dto.response.ArtistArrivalAlertResponse;
import com.jogakbo.domain.artist.entity.ArtistArrivalAlert;
import com.jogakbo.domain.artist.repository.ArtistArrivalAlertRepository;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

@Service
@RequiredArgsConstructor
public class ArtistArrivalAlertService {
    private final ArtistArrivalAlertRepository alerts;
    private final MemberAccess memberAccess;

    @Transactional(readOnly = true)
    public ArtistArrivalAlertResponse getStatus(Long memberId, String keyword) {
        String normalized = normalize(keyword);
        return getStatus(memberId, normalized, normalized.getBytes(StandardCharsets.UTF_8));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ArtistArrivalAlertResponse request(Long memberId, String keyword) {
        String normalized = normalize(keyword);
        byte[] key = normalized.getBytes(StandardCharsets.UTF_8);
        memberAccess.lockFan(memberId);
        if (!alerts.existsByMemberIdAndKeywordKey(memberId, key)) {
            alerts.save(new ArtistArrivalAlert(memberId, normalized, key));
        }
        return getStatus(memberId, normalized, key);
    }

    private ArtistArrivalAlertResponse getStatus(Long memberId, String keyword, byte[] keywordKey) {
        ArtistArrivalAlertRepository.Status status = alerts.findStatus(keywordKey, memberId);
        return new ArtistArrivalAlertResponse(keyword, status.getWaitingCount(), status.getRequested());
    }

    private String normalize(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            throw new InvalidInputException("keyword: 필수입니다.");
        }
        String stripped = keyword.strip();
        if (stripped.codePointCount(0, stripped.length()) > 30) {
            throw new InvalidInputException("keyword: 30자 이하로 입력해 주세요.");
        }
        char[] characters = stripped.toCharArray();
        for (int i = 0; i < characters.length; i++) {
            char letter = characters[i];
            if (letter >= 'A' && letter <= 'Z') {
                characters[i] = (char) (letter + ('a' - 'A'));
            }
        }
        return new String(characters);
    }
}
