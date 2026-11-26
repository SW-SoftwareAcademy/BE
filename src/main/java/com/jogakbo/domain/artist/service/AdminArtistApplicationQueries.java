package com.jogakbo.domain.artist.service;

import com.jogakbo.domain.artist.dto.response.AdminArtistApplicationResponse;
import com.jogakbo.domain.artist.dto.response.ArtistApplicationResponse;
import com.jogakbo.domain.artist.entity.ArtistRequest;
import com.jogakbo.domain.artist.exception.ArtistApplicationErrorCode;
import com.jogakbo.domain.artist.repository.ArtistRequestRepository;
import com.jogakbo.domain.file.exception.FileErrorCode;
import com.jogakbo.domain.file.service.ProfileFileService;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.global.common.PageInfo;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminArtistApplicationQueries {
    private static final int MAX_PREVIEW_PAGES = 6;
    private final ArtistRequestRepository requests;
    private final MemberRepository members;
    private final MemberAccess access;
    private final ProfileFileService files;
    private final PortfolioReviewLinks links;

    public AdminArtistApplicationResponse.Search list(Long adminId, String keyword, ArtistRequest.Status status, Pageable page) {
        access.findAdmin(adminId);
        String term = keyword.strip().toLowerCase(Locale.ROOT);
        var results = requests.searchApplications(status, term, page);
        long expires = links.expiresAt();
        var items = results.getContent().stream().map(request -> {
            List<Long> attachmentIds = request.getPortfolioFileIds();
            String thumbnail = attachmentIds.isEmpty() ? null
                    : links.url(adminId, request.getId(), attachmentIds.getFirst(), 1, expires);
            return new AdminArtistApplicationResponse.Item(request.getId(), request.getArtistName(),
                    request.getRomanizedName(), request.getStatus(), request.getCreatedAt(), request.genreCodes(), thumbnail, request.getReviewedAt());
        }).toList();
        var counts = new EnumMap<ArtistRequest.Status, Long>(ArtistRequest.Status.class);
        for (ArtistRequest.Status state : ArtistRequest.Status.values()) counts.put(state, 0L);
        requests.countApplications(term).forEach(row -> counts.put(row.getStatus(), row.getTotal()));
        return new AdminArtistApplicationResponse.Search(items, PageInfo.from(results), counts);
    }

    public AdminArtistApplicationResponse.Detail detail(Long adminId, Long applicationId) {
        access.findAdmin(adminId);
        ArtistRequest request = application(applicationId);
        var member = members.findById(request.getMemberId()).orElseThrow(AdminArtistApplicationQueries::notFound);
        var attachments = new ArrayList<AdminArtistApplicationResponse.PortfolioFile>();
        var previews = new ArrayList<AdminArtistApplicationResponse.PreviewPage>();
        int totalPages = 0;
        long expires = links.expiresAt();
        for (var file : files.ownedPortfolioFiles(member.getId(), request.getPortfolioFileIds())) {
            attachments.add(new AdminArtistApplicationResponse.PortfolioFile(file.getId(), file.getOriginalName(),
                    file.getContentType(), links.url(adminId, applicationId, file.getId(), 0, expires)));
            int pages = files.portfolioPageCount(file);
            totalPages += pages;
            for (int page = 1; page <= pages && previews.size() < MAX_PREVIEW_PAGES; page++) {
                previews.add(new AdminArtistApplicationResponse.PreviewPage(file.getId(), page,
                        links.url(adminId, applicationId, file.getId(), page, expires)));
            }
        }
        var rejection = request.getRejectionTitle() == null ? null
                : new ArtistApplicationResponse.Rejection(request.getRejectionTitle(), request.getRejectionDescription());
        return new AdminArtistApplicationResponse.Detail(applicationId, member.getId(), request.getStatus(),
                request.getVersion(), request.getArtistName(), request.getRomanizedName(), member.getEmail(),
                member.getCountryCode(), request.genreCodes(), request.getIntroduction(), request.getChannels(),
                request.getSnsUrl(), request.getVerificationCode(), request.isVerificationChecked(), request.getPortfolioUrl(),
                attachments, request.getReviewedAt(), rejection, List.of(), attachments.size(), totalPages, previews, request.getCreatedAt());
    }

    public ProfileFileService.FileContent portfolio(Long adminId, Long applicationId, Long fileId, int page,
                                                     long expires, String signature) {
        access.findAdmin(adminId);
        links.requireValid(adminId, applicationId, fileId, page, expires, signature);
        var request = application(applicationId);
        if (!request.getPortfolioFileIds().contains(fileId)) {
            throw new CustomException(FileErrorCode.FILE_NOT_FOUND);
        }
        var file = files.ownedPortfolioFiles(request.getMemberId(), List.of(fileId)).getFirst();
        return page == 0 ? files.readPortfolio(file) : files.readPortfolioPage(file, page);
    }

    private ArtistRequest application(Long id) {
        return requests.findByIdAndType(id, ArtistRequest.Type.APPLICATION)
                .orElseThrow(AdminArtistApplicationQueries::notFound);
    }

    private static CustomException notFound() {
        return new CustomException(ArtistApplicationErrorCode.REVIEW_TARGET_NOT_FOUND);
    }
}
