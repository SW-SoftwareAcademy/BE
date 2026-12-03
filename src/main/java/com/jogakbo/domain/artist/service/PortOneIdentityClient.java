package com.jogakbo.domain.artist.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.artist.exception.ArtistIdentityErrorCode;
import com.jogakbo.global.exception.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;

/** 포트원 V2 본인인증 단건 조회. 본인인증 채널은 결제 채널과 따로 설정한다. */
@Component
public class PortOneIdentityClient {
    private final String storeId;
    private final String channelKey;
    private final String apiSecret;
    private final boolean allowTestChannel;
    private final RestClient rest;

    @Autowired
    public PortOneIdentityClient(@Value("${app.portone.store-id:}") String storeId,
                                 @Value("${app.portone.identity-channel-key:}") String channelKey,
                                 @Value("${app.portone.api-secret:}") String apiSecret,
                                 @Value("${app.portone.identity-allow-test:false}") boolean allowTestChannel,
                                 RestClient.Builder builder) {
        this(storeId, channelKey, apiSecret, allowTestChannel, builder, "https://api.portone.io");
    }

    PortOneIdentityClient(String storeId, String channelKey, String apiSecret, boolean allowTestChannel,
                          RestClient.Builder builder, String baseUrl) {
        this.storeId = storeId;
        this.channelKey = channelKey;
        this.apiSecret = apiSecret;
        this.allowTestChannel = allowTestChannel;
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(8));
        rest = builder.baseUrl(baseUrl).requestFactory(factory)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "PortOne " + apiSecret).build();
    }

    public boolean configured() {
        return !storeId.isBlank() && !channelKey.isBlank() && !apiSecret.isBlank();
    }

    public String storeId() { return storeId; }

    public String channelKey() { return channelKey; }

    /** 다른 채널의 결과는 인정하지 않는다. 시험 채널은 명시적으로 허용한 환경에서만 인정한다. */
    public boolean accepts(JsonNode channel) {
        String type = channel.path("type").asText();
        return channelKey.equals(channel.path("key").asText())
                && ("LIVE".equals(type) || allowTestChannel && "TEST".equals(type));
    }

    /** 아직 인증창을 열지 않은 거래는 포트원에 없을 수 있다. */
    public Optional<JsonNode> lookup(String verificationId) {
        try {
            return Optional.ofNullable(rest.get()
                    .uri(uri -> uri.path("/identity-verifications/{id}").queryParam("storeId", storeId).build(verificationId))
                    .retrieve().body(JsonNode.class));
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) {
                return Optional.empty();
            }
            throw new CustomException(ArtistIdentityErrorCode.UNAVAILABLE);
        } catch (RestClientException e) {
            throw new CustomException(ArtistIdentityErrorCode.UNAVAILABLE);
        }
    }
}
