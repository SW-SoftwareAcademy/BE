package com.jogakbo.domain.member.dto.response;

import com.jogakbo.domain.member.entity.MemberAddress;

public record MemberAddressResponse(Long addressId, String name, String recipientName, String phoneNumber,
                                    String countryCode, String address, String addressDetail, boolean isDefault) {
    public static MemberAddressResponse from(MemberAddress address) {
        return new MemberAddressResponse(address.getId(), address.getName(), address.getRecipientName(),
                address.getPhoneNumber(), address.getCountryCode(), address.getAddress(), address.getAddressDetail(),
                address.isDefaultAddress());
    }
}
