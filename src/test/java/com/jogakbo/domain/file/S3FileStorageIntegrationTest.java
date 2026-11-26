package com.jogakbo.domain.file;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.file.repository.StoredFileRepository;
import com.jogakbo.domain.file.service.ProfileFileService;
import com.jogakbo.domain.file.storage.FileStorage;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** DEC-013 S3 저장소: 업로드·조회·비공개 포트폴리오 PDF·롤백 정리·원본 없음. S3는 경로 방식 모의 서버(서명 검증 없음)로 대체한다. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:s3_files;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.auth.password-reset-link-base-url=https://test.example.com/reset",
        "app.jwt.secret=test-jwt-secret-key-with-at-least-32-characters",
        "app.files.storage=s3", "app.files.s3.bucket=jogakbo-test", "app.files.s3.prefix=uploads/test",
        "app.files.s3.path-style=true", "app.files.s3.access-key-id=test-access", "app.files.s3.secret-access-key=test-secret"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
class S3FileStorageIntegrationTest {
    private static final String FILES = "/api/v1/files";
    private static final FakeS3 S3 = FakeS3.start();

    @TempDir
    static Path unusedLocalDirectory;

    @DynamicPropertySource
    static void s3(DynamicPropertyRegistry properties) {
        properties.add("app.files.s3.endpoint", () -> "http://127.0.0.1:" + S3.port());
        properties.add("app.files.storage-directory", () -> unusedLocalDirectory.toString());
    }

    @AfterAll
    static void stop() {
        S3.server.stop(0);
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired MemberRepository members;
    @Autowired SessionService sessions;
    @Autowired StoredFileRepository storedFiles;
    @Autowired ProfileFileService files;
    @Autowired FileStorage storage;
    @Autowired PlatformTransactionManager transactions;

    @BeforeEach
    void reset() {
        S3.objects.clear();
    }

    @Test
    void storesImagesInTheBucketAndServesThemThroughTheSameUrl() throws Exception {
        assertThat(storage.type()).isEqualTo("s3");
        String token = bearer("s3owner");
        byte[] bytes = png();
        String response = mvc.perform(multipart(FILES).file(new MockMultipartFile("file", "photo.png", "image/png", bytes))
                        .param("purpose", "PROFILE_IMAGE").header("Authorization", token))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        JsonNode data = json.readTree(response).path("data");
        String path = URI.create(data.path("url").asText()).getPath();
        String key = path.substring(FILES.length() + 1);

        FakeS3.Stored stored = S3.objects.get("/jogakbo-test/uploads/test/" + key);
        assertThat(stored).isNotNull();
        assertThat(stored.bytes()).isEqualTo(bytes);
        assertThat(stored.contentType()).isEqualTo("image/png");
        try (var local = Files.list(unusedLocalDirectory)) {
            assertThat(local).isEmpty();
        }
        mvc.perform(get(path)).andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(bytes));

        S3.objects.clear();
        mvc.perform(get(path)).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("FILE404_01"));
    }

    @Test
    void rendersPrivatePortfolioPdfFromTheBucketAndRejectsBrokenPdfWithoutStoringIt() throws Exception {
        String token = bearer("s3portfolio");
        var output = new ByteArrayOutputStream();
        try (var pdf = new PDDocument()) {
            pdf.addPage(new PDPage());
            pdf.addPage(new PDPage());
            pdf.save(output);
        }
        String response = mvc.perform(multipart(FILES).file(new MockMultipartFile("file", "portfolio.pdf", "application/pdf", output.toByteArray()))
                        .param("purpose", "ARTIST_PORTFOLIO").header("Authorization", token))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.url").value(org.hamcrest.Matchers.nullValue())).andReturn().getResponse().getContentAsString();
        long fileId = json.readTree(response).at("/data/fileId").asLong();
        var file = storedFiles.findById(fileId).orElseThrow();
        mvc.perform(get(FILES + "/" + file.getStorageKey())).andExpect(status().isNotFound());
        assertThat(files.portfolioPageCount(file)).isEqualTo(2);
        var page = files.readPortfolioPage(file, 2);
        assertThat(page.contentType()).isEqualTo(MediaType.IMAGE_PNG);
        assertThat(page.size()).isPositive();
        assertThat(files.readPortfolio(file).resource().getContentAsByteArray()).isEqualTo(output.toByteArray());

        int before = S3.objects.size();
        mvc.perform(multipart(FILES).file(new MockMultipartFile("file", "broken.pdf", "application/pdf",
                                "%PDF-1.7 broken".getBytes(StandardCharsets.US_ASCII)))
                        .param("purpose", "ARTIST_PORTFOLIO").header("Authorization", token))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FILE400_01"));
        assertThat(S3.objects).hasSize(before);
    }

    @Test
    void removesTheUploadedObjectWhenTheTransactionRollsBack() throws Exception {
        Member fan = members.saveAndFlush(Member.createLocal("s3rollback@example.com", "unused", "s3rollback", "KR", "ko"));
        var template = new TransactionTemplate(transactions);
        assertThatThrownBy(() -> template.executeWithoutResult(status -> {
            files.upload(fan.getId(), "PROFILE_IMAGE", new MockMultipartFile("file", "photo.png", "image/png", png()));
            assertThat(S3.objects).hasSize(1);
            throw new IllegalStateException("rollback");
        })).hasMessage("rollback");
        assertThat(S3.objects).isEmpty();
        assertThat(storedFiles.findAll().stream().filter(f -> f.getUploaderId().equals(fan.getId()))).isEmpty();
    }

    private String bearer(String nickname) {
        Member member = members.saveAndFlush(Member.createLocal(nickname + "@example.com", "unused", nickname, "KR", "ko"));
        return "Bearer " + sessions.create(member).accessToken();
    }

    private static byte[] png() {
        try {
            var bytes = new ByteArrayOutputStream();
            ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", bytes);
            return bytes.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** 경로 방식 S3 최소 모의 서버: PUT/GET/HEAD/DELETE 객체만. */
    static final class FakeS3 {
        final HttpServer server;
        final Map<String, Stored> objects = new ConcurrentHashMap<>();

        private FakeS3(HttpServer server) {
            this.server = server;
        }

        static FakeS3 start() {
            try {
                var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
                var fake = new FakeS3(server);
                server.createContext("/", fake::handle);
                server.start();
                return fake;
            } catch (IOException exception) {
                throw new IllegalStateException(exception);
            }
        }

        int port() {
            return server.getAddress().getPort();
        }

        private void handle(HttpExchange exchange) throws IOException {
            String path = exchange.getRequestURI().getPath();
            try (exchange) {
                switch (exchange.getRequestMethod()) {
                    case "PUT" -> {
                        byte[] body = exchange.getRequestBody().readAllBytes();
                        // SDK는 HTTP 엔드포인트에 서명 본문을 aws-chunked로 보낸다(실제 S3는 그대로 받음).
                        if (new String(body, 0, Math.min(body.length, 40), StandardCharsets.ISO_8859_1).matches("(?s)[0-9a-f]+;chunk-signature=.*")) {
                            body = decodeAwsChunked(body);
                        }
                        objects.put(path, new Stored(body, exchange.getRequestHeaders().getFirst("Content-Type")));
                        exchange.getResponseHeaders().add("ETag", "\"fake\"");
                        exchange.sendResponseHeaders(200, -1);
                    }
                    case "GET", "HEAD" -> {
                        Stored stored = objects.get(path);
                        if (stored == null) {
                            byte[] error = "<Error><Code>NoSuchKey</Code><Message>missing</Message></Error>".getBytes(StandardCharsets.UTF_8);
                            exchange.getResponseHeaders().add("Content-Type", "application/xml");
                            exchange.sendResponseHeaders(404, "HEAD".equals(exchange.getRequestMethod()) ? -1 : error.length);
                            if (!"HEAD".equals(exchange.getRequestMethod())) exchange.getResponseBody().write(error);
                            return;
                        }
                        exchange.getResponseHeaders().add("Content-Type", stored.contentType());
                        exchange.getResponseHeaders().add("ETag", "\"fake\"");
                        if ("HEAD".equals(exchange.getRequestMethod())) {
                            exchange.getResponseHeaders().add("Content-Length", Integer.toString(stored.bytes().length));
                            exchange.sendResponseHeaders(200, -1);
                        } else {
                            exchange.sendResponseHeaders(200, stored.bytes().length);
                            exchange.getResponseBody().write(stored.bytes());
                        }
                    }
                    case "DELETE" -> {
                        objects.remove(path);
                        exchange.sendResponseHeaders(204, -1);
                    }
                    default -> exchange.sendResponseHeaders(405, -1);
                }
            }
        }

        /** aws-chunked 본문: "hex크기;chunk-signature=..." 줄, 데이터, 줄바꿈이 반복되고 크기 0에서 끝난다. */
        private static byte[] decodeAwsChunked(byte[] body) {
            var out = new ByteArrayOutputStream();
            int i = 0;
            while (i < body.length) {
                int lineEnd = indexOf(body, i);
                String header = new String(body, i, lineEnd - i, StandardCharsets.US_ASCII);
                int size = Integer.parseInt(header.split(";")[0].trim(), 16);
                i = lineEnd + 2;
                if (size == 0) break;
                out.write(body, i, size);
                i += size + 2;
            }
            return out.toByteArray();
        }

        private static int indexOf(byte[] body, int from) {
            for (int i = from; i < body.length - 1; i++) if (body[i] == 13 && body[i + 1] == 10) return i;
            throw new IllegalStateException("bad chunk");
        }

        record Stored(byte[] bytes, String contentType) {}
    }
}
