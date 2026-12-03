package com.jogakbo.domain.member.entity;

import com.jogakbo.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "member_addresses", indexes = @Index(name = "idx_member_addresses_member_default",
        columnList = "member_id,is_default,id"))
public class MemberAddress extends BaseTimeEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(nullable = false, length = 30)
    private String name;

    @Column(nullable = false, length = 50)
    private String recipientName;

    @Column(nullable = false, length = 30)
    private String phoneNumber;

    @Column(nullable = false, length = 2)
    private String countryCode;

    @Column(nullable = false, length = 255)
    private String address;

    @Column(length = 255)
    private String addressDetail;

    @Column(name = "is_default", nullable = false)
    private boolean defaultAddress;

    private java.time.LocalDateTime deletedAt;

    public void delete(java.time.LocalDateTime now) {
        defaultAddress = false;
        deletedAt = now;
    }

    public void changeDefault(boolean defaultAddress) {
        this.defaultAddress = defaultAddress;
    }

    public void update(String name, String recipientName, String phoneNumber, String countryCode,
                       String address, String addressDetail) {
        this.name = name;
        this.recipientName = recipientName;
        this.phoneNumber = phoneNumber;
        this.countryCode = countryCode;
        this.address = address;
        this.addressDetail = addressDetail;
    }

    public static MemberAddress create(Long memberId, String name, String recipientName, String phoneNumber,
                                       String countryCode, String address, String addressDetail, boolean defaultAddress) {
        MemberAddress record = new MemberAddress();
        record.memberId = memberId;
        record.name = name;
        record.recipientName = recipientName;
        record.phoneNumber = phoneNumber;
        record.countryCode = countryCode;
        record.address = address;
        record.addressDetail = addressDetail;
        record.defaultAddress = defaultAddress;
        return record;
    }
}
