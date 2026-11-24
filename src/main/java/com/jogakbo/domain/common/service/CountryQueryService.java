package com.jogakbo.domain.common.service;

import com.jogakbo.domain.common.dto.response.CountriesResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class CountryQueryService {
    // Preserve the design's JP/US/PH order and append KR, explicitly approved for the common list.
    private static final List<CountryNames> COUNTRIES = List.of(
            new CountryNames("JP", true, Map.of("ko", "일본", "en", "Japan", "ja", "日本", "fil", "Hapon")),
            new CountryNames("US", true, Map.of("ko", "미국", "en", "United States", "ja", "アメリカ", "fil", "Estados Unidos")),
            new CountryNames("PH", true, Map.of("ko", "필리핀", "en", "Philippines", "ja", "フィリピン", "fil", "Pilipinas")),
            new CountryNames("KR", false, Map.of("ko", "한국", "en", "South Korea", "ja", "韓国", "fil", "Timog Korea"))
    );
    private final QueryLanguage languages;

    public CountriesResponse list(String lang, Long memberId) {
        String language = languages.resolve(lang, memberId);
        return new CountriesResponse(COUNTRIES.stream().map(country -> new CountriesResponse.Country(
                country.code(), country.names().get(language), country.usdcAvailable())).toList());
    }

    private record CountryNames(String code, boolean usdcAvailable, Map<String, String> names) {}
}
