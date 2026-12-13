package com.jogakbo.domain.artist.service;

import com.jogakbo.domain.artist.dto.request.ArtistApplicationRequest;
import com.jogakbo.domain.artist.dto.response.ArtistApplicationResponse;
import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.entity.ArtistRequest;
import com.jogakbo.domain.artist.exception.ArtistApplicationErrorCode;
import com.jogakbo.domain.artist.repository.ArtistRequestRepository;
import com.jogakbo.domain.auth.service.SignupNames;
import com.jogakbo.domain.file.exception.FileErrorCode;
import com.jogakbo.domain.file.service.ProfileFileService;
import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.terms.service.TermsService;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ArtistApplicationService {
    private final MemberAccess members;
    private final ArtistRequestRepository requests;
    private final ArtistNames names;
    private final TermsService terms;
    private final ProfileFileService files;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ArtistApplicationResponse.Submitted apply(Long memberId, ArtistApplicationRequest request) {
        var member = members.lockUser(memberId);
        if (member.getArtistStatus() == ArtistStatus.REVOKED) {
            throw new CustomException(com.jogakbo.global.exception.GlobalErrorCode.ACCESS_DENIED);
        }
        if (member.getArtistStatus() == ArtistStatus.APPROVED) {
            throw new CustomException(ArtistApplicationErrorCode.ARTIST_ALREADY_APPROVED);
        }
        if (requests.existsByMemberIdAndTypeAndStatus(memberId, ArtistRequest.Type.APPLICATION, ArtistRequest.Status.PENDING)) {
            throw new CustomException(ArtistApplicationErrorCode.APPLICATION_ALREADY_PENDING);
        }
        String name = SignupNames.normalize(request.artistName(), MemberType.ARTIST);
        names.requireAvailable(name, memberId);
        String snsUrl = optionalUrl("snsUrl", request.snsUrl());
        String portfolioUrl = optionalUrl("portfolioUrl", request.portfolioUrl());
        List<Long> fileIds = request.portfolioFileIds() == null ? List.of() : request.portfolioFileIds();
        if (snsUrl == null && portfolioUrl == null && fileIds.isEmpty()) {
            throw new CustomException(ArtistApplicationErrorCode.PORTFOLIO_REQUIRED);
        }
        if (new HashSet<>(fileIds).size() != fileIds.size()) {
            throw new InvalidInputException("portfolioFileIds: 중복 파일을 보낼 수 없습니다.");
        }
        files.ownedPortfolioFiles(memberId, fileIds);
        terms.acceptArtist(memberId, request.agreements());

        String genres = request.genres() == null ? null
                : request.genres().stream().distinct().map(Enum::name).collect(Collectors.joining(","));
        ArtistRequest saved = requests.save(ArtistRequest.application(memberId, name, request.romanizedName(),
                snsUrl, portfolioUrl, fileIds, genres, request.introduction(), validateChannels(request.channels())));
        member.updateArtistStatus(ArtistStatus.PENDING);
        return ArtistApplicationResponse.Submitted.from(saved);
    }

    @Transactional(readOnly = true)
    public ArtistApplicationResponse.Detail myApplication(Long memberId) {
        members.findUser(memberId);
        ArtistRequest request = latest(memberId);
        var attachments = files.ownedPortfolioFiles(memberId, request.getPortfolioFileIds()).stream()
                .map(file -> new ArtistApplicationResponse.PortfolioFile(file.getId(), file.getOriginalName(),
                        ServletUriComponentsBuilder.fromCurrentContextPath()
                                .path("/api/v1/artist-applications/me/portfolio-files/{fileId}")
                                .buildAndExpand(file.getId()).toUriString()))
                .toList();
        var rejection = request.getRejectionTitle() == null ? null
                : new ArtistApplicationResponse.Rejection(request.getRejectionTitle(), request.getRejectionDescription());
        return new ArtistApplicationResponse.Detail(request.getId(), request.getStatus(), request.getCreatedAt(),
                request.getReviewedAt(), request.getArtistName(), request.getSnsUrl(), request.getPortfolioUrl(),
                attachments, rejection);
    }

    @Transactional(readOnly = true)
    public ProfileFileService.FileContent readOwnPortfolio(Long memberId, Long fileId) {
        members.findUser(memberId);
        if (!latest(memberId).getPortfolioFileIds().contains(fileId)) {
            throw new CustomException(FileErrorCode.FILE_NOT_FOUND);
        }
        return files.readPortfolio(files.ownedPortfolioFiles(memberId, List.of(fileId)).getFirst());
    }

    private ArtistRequest latest(Long memberId) {
        return requests.findFirstByMemberIdAndTypeOrderByIdDesc(memberId, ArtistRequest.Type.APPLICATION)
                .orElseThrow(() -> new CustomException(ArtistApplicationErrorCode.APPLICATION_NOT_FOUND));
    }

    static String optionalUrl(String field, String value) {
        if (value == null || value.isBlank()) return null;
        String url = value.strip();
        try {
            URI uri = URI.create(url);
            if (("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getUserInfo() == null
                    && uri.getHost().matches("(?i)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z](?:[a-z0-9-]{0,61}[a-z0-9])?\\.?")) {
                return url;
            }
        } catch (IllegalArgumentException ignored) {
            // Use the same validation response for malformed and unsupported URLs.
        }
        throw new InvalidInputException(field + ": HTTP 또는 HTTPS 주소를 입력해 주세요.");
    }

    private static Artist.Channels validateChannels(Artist.Channels channels) {
        if (channels == null) return null;
        validateChannel("channels.discord", channels.discord());
        validateChannel("channels.kakaoOpenChat", channels.kakaoOpenChat());
        return channels;
    }

    private static void validateChannel(String field, Artist.Channel channel) {
        if (channel != null) optionalUrl(field + ".url", channel.url());
    }
}
