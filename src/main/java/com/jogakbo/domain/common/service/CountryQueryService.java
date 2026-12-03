package com.jogakbo.domain.common.service;

import com.jogakbo.domain.common.dto.response.CountriesResponse;
import com.jogakbo.domain.common.dto.response.RegistrationPolicyResponse;
import com.jogakbo.domain.project.service.ProjectShippingPolicies;
import com.jogakbo.global.common.ExchangeRates;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    private final ProjectShippingPolicies policies;
    private final ExchangeRates exchangeRates;

    @Transactional(readOnly = true)
    public CountriesResponse list(String lang, Long memberId) {
        String language = languages.resolve(lang, memberId);
        var snapshot = policies.registrationSnapshot();
        var shipping = snapshot.shipping().entrySet().stream().sorted(Map.Entry.comparingByKey())
                .map(entry -> new RegistrationPolicyResponse.ShippingCountry(entry.getKey(), entry.getValue(), null)).toList();
        return new CountriesResponse(COUNTRIES.stream().map(country -> new CountriesResponse.Country(
                country.code(), country.names().get(language), country.usdcAvailable(), snapshot.shipping().containsKey(country.code()))).toList(),
                new RegistrationPolicyResponse(snapshot.version(), shipping, exchangeRates.registrationRate().orElse(null), exchangeRates.registrationRates()));
    }

    private record CountryNames(String code, boolean usdcAvailable, Map<String, String> names) {}
}
