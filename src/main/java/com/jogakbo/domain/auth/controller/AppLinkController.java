package com.jogakbo.domain.auth.controller;

import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 비밀번호 재설정 메일 링크를 앱으로 여는 유니버설 링크(iOS)·앱 링크(Android) 설정 파일과,
 * 앱이 없을 때 보이는 안내 페이지. 앱 ID·인증서 지문이 설정되지 않은 플랫폼의 파일은 404로 둔다
 * (잘못된 파일이 기기에 캐시되지 않게).
 */
@Hidden
@RestController
public class AppLinkController {
    public static final String RESET_PATH = "/auth/password/reset";
    private static final String APP_SCHEME_RESET = "jogakbo://auth/password/reset";

    private final List<String> iosAppIds;
    private final String androidPackage;
    private final List<String> androidFingerprints;

    public AppLinkController(@Value("${app.app-links.ios-app-ids:}") String iosAppIds,
                             @Value("${app.app-links.android-package:com.jogakbo.app}") String androidPackage,
                             @Value("${app.app-links.android-sha256-fingerprints:}") String androidFingerprints) {
        this.iosAppIds = split(iosAppIds);
        this.androidPackage = androidPackage.strip();
        this.androidFingerprints = split(androidFingerprints);
    }

    @GetMapping(value = "/.well-known/apple-app-site-association", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> appleAppSiteAssociation() {
        if (iosAppIds.isEmpty()) return ResponseEntity.notFound().build();
        Map<String, Object> details = Map.of(
                "appIDs", iosAppIds,
                "components", List.of(Map.of("/", RESET_PATH, "comment", "비밀번호 재설정")),
                "paths", List.of(RESET_PATH));
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofHours(1)))
                .body(Map.of("applinks", Map.of("apps", List.of(), "details", List.of(details))));
    }

    @GetMapping(value = "/.well-known/assetlinks.json", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<Map<String, Object>>> assetLinks() {
        if (androidPackage.isEmpty() || androidFingerprints.isEmpty()) return ResponseEntity.notFound().build();
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofHours(1))).body(List.of(Map.of(
                "relation", List.of("delegate_permission/common.handle_all_urls"),
                "target", Map.of("namespace", "android_app", "package_name", androidPackage,
                        "sha256_cert_fingerprints", androidFingerprints))));
    }

    /** 앱이 설치되지 않았거나 링크가 앱으로 넘어가지 않은 경우의 안내 페이지. 토큰은 검증하지 않고 앱으로만 넘긴다. */
    @GetMapping(value = RESET_PATH, produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> passwordResetFallback(@RequestParam(required = false) String token) {
        var appLink = UriComponentsBuilder.fromUriString(APP_SCHEME_RESET);
        if (token != null && !token.isBlank()) appLink.queryParam("token", token);
        String href = HtmlUtils.htmlEscape(appLink.encode().build().toUriString());
        String html = """
                <!doctype html>
                <html lang="ko"><head><meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <meta name="robots" content="noindex">
                <title>JOGAKBO 비밀번호 재설정</title></head>
                <body style="font-family:sans-serif;max-width:420px;margin:48px auto;padding:0 20px;line-height:1.6">
                <h1 style="font-size:20px">JOGAKBO 앱에서 비밀번호를 바꿔 주세요</h1>
                <p>앱이 설치된 휴대폰에서 메일의 링크를 다시 누르거나 아래 버튼을 눌러 주세요.</p>
                <p><a href="%s" style="display:inline-block;padding:12px 20px;background:#3b4a7a;color:#fff;border-radius:10px;text-decoration:none">앱에서 열기</a></p>
                <p style="color:#6e675d;font-size:13px">링크는 일정 시간이 지나면 만료돼요. 만료되면 앱에서 재설정 메일을 다시 받아 주세요.</p>
                </body></html>
                """.formatted(href);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header("Referrer-Policy", "no-referrer").contentType(MediaType.TEXT_HTML).body(html);
    }

    private static List<String> split(String value) {
        return value == null ? List.of() : Arrays.stream(value.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList();
    }
}
