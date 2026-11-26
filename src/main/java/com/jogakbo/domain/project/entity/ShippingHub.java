package com.jogakbo.domain.project.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/**
 * 나라별 물류센터. 작가가 국제 발송할 때 받는 곳 이름과 주소를 보여 준다.
 * 운영자가 SQL로 등록하며, 등록 전 나라는 작가 상세의 destination이 null이다.
 */
@Getter
@Entity
@Table(name = "shipping_hubs")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ShippingHub {
    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 2)
    private String countryCode;

    @Column(nullable = false, length = 100)
    private String hubName;

    @Column(nullable = false, length = 500)
    private String address;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    public ShippingHub(String countryCode, String hubName, String address, LocalDateTime updatedAt) {
        this.countryCode = countryCode;
        this.hubName = hubName;
        this.address = address;
        this.updatedAt = updatedAt;
    }
}
