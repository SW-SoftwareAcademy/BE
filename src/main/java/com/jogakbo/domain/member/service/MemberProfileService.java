package com.jogakbo.domain.member.service;

import com.jogakbo.domain.auth.service.SignupNames;
import com.jogakbo.domain.member.dto.request.MemberProfileUpdateRequest;
import com.jogakbo.domain.member.dto.response.MemberMeResponse;
import com.jogakbo.domain.member.dto.response.MemberProfileResponse;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.exception.MemberErrorCode;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.GlobalErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class MemberProfileService {
    private final MemberRepository members;

    @Transactional(readOnly = true)
    public MemberMeResponse getMe(Long memberId) {
        return MemberMeResponse.from(requireFan(members.findById(memberId)));
    }

    @Transactional
    public MemberProfileResponse updateProfile(Long memberId, MemberProfileUpdateRequest request) {
        Member member = requireFan(members.findLockedById(memberId));
        request.validateFields();
        if (request.getNickname() != null) {
            updateNickname(member, request.getNickname());
        }
        if (request.getAgeGroup() != null) {
            member.updateAgeGroup(request.getAgeGroup());
        }
        try {
            members.flush();
        } catch (DataIntegrityViolationException exception) {
            String message = exception.getMostSpecificCause().getMessage();
            if (message != null && message.toLowerCase(Locale.ROOT).contains("uk_members_type_name")) {
                throw new CustomException(MemberErrorCode.NICKNAME_ALREADY_EXISTS);
            }
            throw exception;
        }
        return MemberProfileResponse.from(member);
    }

    private void updateNickname(Member member, String nickname) {
        String normalized = SignupNames.normalize(nickname, MemberType.FAN);
        String key = SignupNames.key(normalized);
        if (!key.equals(member.getNameKey()) && members.existsByMemberTypeAndNameKey(MemberType.FAN, key)) {
            throw new CustomException(MemberErrorCode.NICKNAME_ALREADY_EXISTS);
        }
        member.updateNickname(normalized);
    }

    private Member requireFan(Optional<Member> result) {
        Member member = result.orElseThrow(() -> new CustomException(GlobalErrorCode.AUTHENTICATION_REQUIRED));
        if (member.getRole() != MemberRole.USER || member.getMemberType() != MemberType.FAN
                || member.getStatus() != MemberStatus.ACTIVE) {
            throw new CustomException(GlobalErrorCode.ACCESS_DENIED);
        }
        return member;
    }
}
