package com.jogakbo.domain.project;

import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReleaseConfigIntegrationTest extends ProjectFeatureTestSupport {
    @Test
    void corsPreflightAllowsAdminOriginAndRequiredHeadersOnly() throws Exception {
        mvc.perform(options("/api/v1/auth/login").header("Origin", "https://jogakbo-admin.vercel.app")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "authorization,content-type,idempotency-key"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "https://jogakbo-admin.vercel.app"));
        mvc.perform(options("/api/v1/auth/login").header("Origin", "https://jogakbo-admin-preview.vercel.app")
                .header("Access-Control-Request-Method", "POST")).andExpect(status().isForbidden());
    }

    @Test
    void defaultAssetLinksKeepsDebugAndAddsReleaseCertificate() throws Exception {
        mvc.perform(get("/.well-known/assetlinks.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].target.package_name").value("com.jogakbo.app"))
                .andExpect(jsonPath("$[0].target.sha256_cert_fingerprints[0]")
                        .value("FA:C6:17:45:DC:09:03:78:6F:B9:ED:E6:2A:96:2B:39:9F:73:48:F0:BB:6F:89:9B:83:32:66:75:91:03:3B:9C"))
                .andExpect(jsonPath("$[0].target.sha256_cert_fingerprints[1]")
                        .value("3F:99:3C:EA:44:5F:70:4C:8E:60:19:27:D2:5B:34:AE:2B:5F:36:B2:7C:64:14:59:84:48:9D:A9:42:EF:24:92"));
    }
}
