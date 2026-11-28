package com.jogakbo.domain.participation.dto.response;

import java.util.Locale;

/** PortOne V2 SDK locale codes supported by the Eximbay checkout integration. */
public enum CardCheckoutLocale {
    KO_KR, EN_US, JA_JP;

    public static CardCheckoutLocale forCountry(String countryCode) {
        if (countryCode == null) return EN_US;
        return switch (countryCode.strip().toUpperCase(Locale.ROOT)) {
            case "KR" -> KO_KR;
            case "JP" -> JA_JP;
            default -> EN_US;
        };
    }
}
