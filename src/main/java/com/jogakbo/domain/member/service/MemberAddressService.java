package com.jogakbo.domain.member.service;

import com.jogakbo.domain.member.dto.response.MemberAddressResponse;
import com.jogakbo.domain.member.dto.response.MemberAddressesResponse;
import com.jogakbo.domain.member.repository.MemberAddressRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MemberAddressService {
    private final MemberAccess memberAccess;
    private final MemberAddressRepository addresses;

    @Transactional(readOnly = true)
    public MemberAddressesResponse list(Long memberId) {
        memberAccess.findFan(memberId);
        return new MemberAddressesResponse(addresses.findAllByMemberIdOrderByDefaultAddressDescIdAsc(memberId)
                .stream().map(MemberAddressResponse::from).toList());
    }
}
