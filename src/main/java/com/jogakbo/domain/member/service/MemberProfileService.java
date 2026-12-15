package com.jogakbo.domain.member.service;

import com.jogakbo.domain.artist.repository.ArtistFollowRepository;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.artist.repository.ArtistRequestRepository;
import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.entity.ArtistRequest;
import com.jogakbo.domain.auth.service.SignupNames;
import com.jogakbo.domain.file.exception.FileErrorCode;
import com.jogakbo.domain.file.service.ProfileFileService;
import com.jogakbo.domain.member.dto.request.MemberProfileUpdateRequest;
import com.jogakbo.domain.member.dto.response.MemberMeResponse;
import com.jogakbo.domain.member.dto.response.MemberMeResponse.DefaultAddress;
import com.jogakbo.domain.member.dto.response.MemberMeResponse.PendingPayment;
import com.jogakbo.domain.member.dto.response.MemberMeResponse.Summary;
import com.jogakbo.domain.member.dto.response.MemberProfileResponse;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.exception.MemberErrorCode;
import com.jogakbo.domain.member.repository.MemberAddressRepository;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.repository.ParticipationPaymentRepository;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.proposal.repository.GoodsProposalRepository;
import com.jogakbo.domain.survey.repository.SurveyResponseRepository;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.GlobalErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class MemberProfileService {
    private final MemberAccess memberAccess;
    private final MemberRepository members;
    private final MemberAddressRepository addresses;
    private final ProfileFileService profileFiles;
    private final ArtistFollowRepository follows;
    private final ParticipationRepository participations;
    private final ParticipationPaymentRepository payments;
    private final ArtistRequestRepository artistRequests;
    private final ArtistRepository artists;
    private final SurveyResponseRepository surveyResponses;
    private final GoodsProposalRepository proposals;

    @Transactional(readOnly = true)
    public MemberMeResponse getMe(Long memberId) {
        Member member = memberAccess.findUser(memberId);
        boolean approvedArtist = member.getArtistStatus() == ArtistStatus.APPROVED;
        if (member.getMemberType() != MemberType.FAN && !approvedArtist) {
            throw new CustomException(GlobalErrorCode.ACCESS_DENIED);
        }
        DefaultAddress defaultAddress = addresses.findFirstByMemberIdAndDefaultAddressTrueOrderByIdAsc(memberId)
                .map(DefaultAddress::from).orElse(null);
        var summary = new Summary(follows.countPublicFollowings(memberId),
                participations.countTickets(memberId, ParticipationStatus.PAST, LocalDateTime.now()), surveyResponses.countByMemberId(memberId),
                proposals.countByMemberId(memberId));
        var pendingPayment = payments.findPendingForMember(memberId, LocalDateTime.now(), Pageable.ofSize(1)).stream()
                .findFirst()
                .map(payment -> new PendingPayment(payment.getParticipationId(), payment.getProjectTitle(),
                        payment.getPaymentDeadline()))
                .orElse(null);
        var application = artistRequests.findFirstByMemberIdAndTypeOrderByIdDesc(memberId, ArtistRequest.Type.APPLICATION)
                .map(request -> new MemberMeResponse.ArtistApplication(request.getStatus(), request.getCreatedAt()))
                .orElse(null);
        Long artistId = approvedArtist ? artists.findByMemberId(memberId).map(Artist::getId).orElse(null) : null;
        return MemberMeResponse.from(member, currentPhotoUrl(member), defaultAddress, summary, pendingPayment,
                artistId, application);
    }

    @Transactional
    public MemberProfileResponse updateProfile(Long memberId, MemberProfileUpdateRequest request) {
        Member member = memberAccess.lockFan(memberId);
        request.validateFields();
        if (request.getNickname() != null) {
            updateNickname(member, request.getNickname());
        }
        if (request.getAgeGroup() != null) {
            member.updateAgeGroup(request.getAgeGroup());
        }
        String profileImageUrl = request.hasProfileImageFileId()
                ? updatePhoto(member, request.getProfileImageFileId()) : currentPhotoUrl(member);
        try {
            members.flush();
        } catch (DataIntegrityViolationException exception) {
            String message = exception.getMostSpecificCause().getMessage();
            if (message != null && message.toLowerCase(Locale.ROOT).contains("uk_members_type_name")) {
                throw new CustomException(MemberErrorCode.NICKNAME_ALREADY_EXISTS);
            }
            throw exception;
        }
        return MemberProfileResponse.from(member, profileImageUrl);
    }

    private String updatePhoto(Member member, Long fileId) {
        String storageKey = fileId == null ? null : profileFiles.findOwnedImageKey(member.getId(), fileId)
                .orElseThrow(() -> new CustomException(FileErrorCode.FILE_NOT_FOUND));
        member.updateProfileImage(storageKey);
        return currentPhotoUrl(member);
    }

    private String currentPhotoUrl(Member member) {
        String storageKey = member.getProfileImageKey();
        return storageKey == null ? null : profileFiles.findImageUrl(storageKey).orElse(null);
    }

    private void updateNickname(Member member, String nickname) {
        String normalized = SignupNames.normalize(nickname, MemberType.FAN);
        String key = SignupNames.key(normalized);
        if (!key.equals(member.getNameKey()) && members.existsByMemberTypeAndNameKey(MemberType.FAN, key)) {
            throw new CustomException(MemberErrorCode.NICKNAME_ALREADY_EXISTS);
        }
        member.updateNickname(normalized);
    }

}
