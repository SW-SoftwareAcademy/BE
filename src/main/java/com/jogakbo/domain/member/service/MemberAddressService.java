package com.jogakbo.domain.member.service;

import com.jogakbo.domain.member.dto.request.MemberAddressCreateRequest;
import com.jogakbo.domain.member.dto.request.MemberAddressUpdateRequest;
import com.jogakbo.domain.member.dto.response.MemberAddressResponse;
import com.jogakbo.domain.member.dto.response.MemberAddressesResponse;
import com.jogakbo.domain.member.entity.MemberAddress;
import com.jogakbo.domain.member.exception.MemberErrorCode;
import com.jogakbo.domain.member.repository.MemberAddressRepository;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class MemberAddressService {
    private static final Set<String> SUPPORTED_COUNTRIES = Set.of("KR", "JP", "US", "PH");

    private final MemberAccess memberAccess;
    private final MemberAddressRepository addresses;

    @Transactional(readOnly = true)
    public MemberAddressesResponse list(Long memberId) {
        memberAccess.findUser(memberId);
        return new MemberAddressesResponse(addresses.findAllByMemberIdOrderByDefaultAddressDescIdAsc(memberId)
                .stream().map(MemberAddressResponse::from).toList());
    }

    @Transactional
    public MemberAddressResponse create(Long memberId, MemberAddressCreateRequest request) {
        String country = normalizeCountry(request.countryCode());
        // Serialize changes to a member's default address, including simultaneous first registrations.
        memberAccess.lockUser(memberId);
        var currentDefault = addresses.findFirstByMemberIdAndDefaultAddressTrueOrderByIdAsc(memberId);
        boolean primary = currentDefault.isEmpty() || Boolean.TRUE.equals(request.isDefault());
        if (primary) {
            currentDefault.ifPresent(address -> address.changeDefault(false));
        }
        MemberAddress address = MemberAddress.create(memberId, request.name().strip(), request.recipientName().strip(),
                request.phoneNumber().strip(), country, request.address().strip(), cleanDetail(request.addressDetail()), primary);
        return MemberAddressResponse.from(addresses.save(address));
    }

    @Transactional
    public MemberAddressResponse edit(Long memberId, Long addressId, MemberAddressUpdateRequest request) {
        memberAccess.lockUser(memberId);
        MemberAddress address = addresses.findByIdAndMemberId(addressId, memberId)
                .filter(existing -> existing.getDeletedAt() == null)
                .orElseThrow(() -> new CustomException(MemberErrorCode.ADDRESS_NOT_FOUND));
        String country = request.getCountryCode() == null ? address.getCountryCode() : normalizeCountry(request.getCountryCode());
        address.update(
                updatedText(request.getName(), address.getName()),
                updatedText(request.getRecipientName(), address.getRecipientName()),
                updatedText(request.getPhoneNumber(), address.getPhoneNumber()),
                country,
                updatedText(request.getAddress(), address.getAddress()),
                request.hasAddressDetail() ? cleanDetail(request.getAddressDetail()) : address.getAddressDetail()
        );
        if (Boolean.TRUE.equals(request.getIsDefault()) && !address.isDefaultAddress()) {
            addresses.findFirstByMemberIdAndDefaultAddressTrueOrderByIdAsc(memberId)
                    .ifPresent(previous -> previous.changeDefault(false));
            address.changeDefault(true);
        }
        if (Boolean.FALSE.equals(request.getIsDefault())) address.changeDefault(false);
        return MemberAddressResponse.from(address);
    }

    @Transactional
    public void delete(Long memberId, Long addressId) {
        memberAccess.lockUser(memberId);
        var address = addresses.findByIdAndMemberId(addressId, memberId)
                .filter(existing -> existing.getDeletedAt() == null)
                .orElseThrow(() -> new CustomException(MemberErrorCode.ADDRESS_NOT_FOUND));
        // Historical tickets retain this row and its foreign key; remove it only from the address book.
        address.delete(java.time.LocalDateTime.now());
    }

    private static String updatedText(String provided, String current) {
        return provided == null ? current : provided.strip();
    }

    static String normalizeCountry(String country) {
        String code = country.toUpperCase(Locale.ROOT);
        if (!SUPPORTED_COUNTRIES.contains(code)) {
            throw new InvalidInputException("countryCode: 지원하지 않는 배송 국가입니다.");
        }
        return code;
    }

    private static String cleanDetail(String detail) {
        return detail == null || detail.isBlank() ? null : detail.strip();
    }
}
