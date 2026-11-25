package com.jogakbo.domain.project.service;

import java.util.Locale;
import java.util.Set;

public final class ShipmentTrackingLinks {
    private static final Set<String> EMS = Set.of("EMS", "KOREA_POST_EMS", "우체국EMS");
    private static final String EMS_LOOKUP = "https://trace.epost.go.kr/xtts/servlet/kpl.tts.common.svl.SttSVL"
            + "?target_command=kpl.tts.tt.epost.cmd.RetrieveEmsTraceEngCmd"
            + "&JspURI=%2Fxtts%2Ftt%2Fepost%2Fems%2FEmsSearchResultEng.jsp&POST_CODE=";

    private ShipmentTrackingLinks() {}

    public static String resolve(String carrier, String number, String storedUrl) {
        if (storedUrl != null && !storedUrl.isBlank()) return storedUrl;
        if (carrier == null || number == null) return null;
        String normalizedCarrier = carrier.replace(" ", "").toUpperCase(Locale.ROOT);
        String normalizedNumber = number.replace(" ", "").toUpperCase(Locale.ROOT);
        return EMS.contains(normalizedCarrier) && normalizedNumber.matches("[A-Z]{2}[0-9]{9}[A-Z]{2}")
                ? EMS_LOOKUP + normalizedNumber : null;
    }
}
