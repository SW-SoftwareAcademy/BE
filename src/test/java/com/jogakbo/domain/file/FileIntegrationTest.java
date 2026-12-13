package com.jogakbo.domain.file;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.file.repository.StoredFileRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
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
import org.springframework.test.web.servlet.ResultActions;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "springdoc.api-docs.enabled=true",
        "spring.datasource.url=jdbc:h2:mem:profile_files;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.auth.password-reset-link-base-url=https://test.example.com/reset",
        "app.jwt.secret=test-jwt-secret-key-with-at-least-32-characters"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
class FileIntegrationTest {
    private static final String FILES = "/api/v1/files";
    private static final String MY_PROFILE = "/api/v1/members/me";

    @TempDir
    static Path uploads;

    @DynamicPropertySource
    static void configureTestStorage(DynamicPropertyRegistry properties) {
        properties.add("app.files.storage-directory", () -> uploads.toString());
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired MemberRepository members;
    @Autowired SessionService sessions;
    @Autowired StoredFileRepository storedFiles;

    @Test
    void documentsTheProfileImagePurposeAsAnUploadOption() throws Exception {
        String document = mvc.perform(get("/v3/api-docs").header("Authorization", bearer("fileswagger")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode upload = json.readTree(document).path("paths").path(FILES).path("post");
        JsonNode purpose = StreamSupport.stream(upload.path("parameters").spliterator(), false)
                .filter(parameter -> "purpose".equals(parameter.path("name").asText()))
                .findFirst().orElseThrow();
        assertThat(purpose.path("description").asText()).isNotBlank();
        assertThat(upload.at("/requestBody/content/multipart~1form-data/schema/properties/file/description").asText()).isNotBlank();
        JsonNode purposeSchema = purpose.path("schema");
        assertThat(purposeSchema.path("enum").toString())
                .isEqualTo("[\"PROFILE_IMAGE\",\"ARTIST_PROFILE_IMAGE\",\"ARTIST_COVER_IMAGE\",\"PROJECT_IMAGE\",\"POST_IMAGE\",\"REVIEW_IMAGE\",\"ARTIST_PORTFOLIO\"]");
        assertThat(purposeSchema.path("default").asText()).isEqualTo("PROFILE_IMAGE");
    }

    @Test
    void savesAnImageWithAServerGeneratedNameAndServesItFromTheReturnedUrl() throws Exception {
        String token = bearer("fileowner");
        byte[] bytes = png();
        JsonNode data = uploaded(token, new MockMultipartFile("file", "../photo.jpg", "text/plain", bytes));
        String path = URI.create(data.path("url").asText()).getPath();

        assertThat(data.path("fileId").asLong()).isPositive();
        assertThat(data.path("fileName").asText()).isEqualTo("photo.jpg");
        assertThat(data.path("contentType").asText()).isEqualTo("image/png");
        assertThat(data.path("size").asLong()).isEqualTo(bytes.length);
        assertThat(path).matches("/api/v1/files/[a-f0-9-]{36}\\.png");
        assertThat(Files.readAllBytes(uploads.resolve(Path.of(path.substring(FILES.length() + 1))))).isEqualTo(bytes);
        mvc.perform(get(path)).andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(bytes));
    }

    @Test
    void rejectsMissingOrMultipleFilesAndRequiresAuthentication() throws Exception {
        String token = bearer("filecheck");
        MockMultipartFile picture = new MockMultipartFile("file", "photo.png", "image/png", png());
        mvc.perform(multipart(FILES).file(picture).param("purpose", "PROFILE_IMAGE"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH401"));
        mvc.perform(multipart(FILES).param("purpose", "PROFILE_IMAGE").header("Authorization", token))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        mvc.perform(multipart(FILES).file(picture).file(picture).param("purpose", "PROFILE_IMAGE")
                        .header("Authorization", token))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
    }

    @Test
    void keepsPortfolioFilesPrivateAndValidatesPdfContent() throws Exception {
        String token = bearer("portfan");
        var output = new ByteArrayOutputStream();
        try (var pdf = new PDDocument()) {
            pdf.addPage(new PDPage());
            pdf.save(output);
        }
        var document = new MockMultipartFile("file", "portfolio.pdf", "application/octet-stream", output.toByteArray());
        var result = mvc.perform(multipart(FILES).file(document).param("purpose", "ARTIST_PORTFOLIO")
                        .header("Authorization", token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.contentType").value("application/pdf"))
                .andExpect(jsonPath("$.data.url").value(nullValue())).andReturn();
        long fileId = json.readTree(result.getResponse().getContentAsString()).at("/data/fileId").asLong();
        String key = storedFiles.findById(fileId).orElseThrow().getStorageKey();
        mvc.perform(get(FILES + "/" + key)).andExpect(status().isNotFound());
        mvc.perform(get(FILES + "/" + key).header("Authorization", token)).andExpect(status().isNotFound());

        var corrupt = new MockMultipartFile("file", "portfolio.pdf", "application/pdf",
                "%PDF-1.7".getBytes(StandardCharsets.US_ASCII));
        mvc.perform(multipart(FILES).file(corrupt).param("purpose", "ARTIST_PORTFOLIO")
                        .header("Authorization", token))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FILE400_01"));
        upload(token, document).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FILE400_01"));
    }

    @Test
    void checksContentInsteadOfMimeTypeAndRejectsFilesOverTenMebibytes() throws Exception {
        String token = bearer("filelimit");
        upload(token, new MockMultipartFile("file", "photo.png", "image/png", new byte[]{1, 2, 3}))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FILE400_01"));
        upload(token, new MockMultipartFile("file", "large.png", "image/png", new byte[10 * 1024 * 1024 + 1]))
                .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.code").value("FILE413_01"));
    }

    @Test
    void rejectsPngWithoutImageDataOrWithCorruptCompressedData() throws Exception {
        String token = bearer("brokenpng");
        byte[] png = png();
        byte[] headerOnly = Arrays.copyOf(png, 33); // PNG signature and IHDR chunk, without IDAT.
        upload(token, new MockMultipartFile("file", "header.png", "image/png", headerOnly))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FILE400_01"));

        // The generated RGB PNG has an IDAT chunk immediately after IHDR.
        png[41] = 0;
        png[42] = 0;
        upload(token, new MockMultipartFile("file", "corrupt.png", "image/png", png))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FILE400_01"));
    }

    @Test
    void enforcesThePngWidthAndHeightLimit() throws Exception {
        String token = bearer("pngsize");
        upload(token, new MockMultipartFile("file", "wide.png", "image/png", png(4096, 1)))
                .andExpect(status().isCreated());
        upload(token, new MockMultipartFile("file", "too-wide.png", "image/png", png(4097, 1)))
                .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.code").value("FILE413_01"));
        upload(token, new MockMultipartFile("file", "too-tall.png", "image/png", png(1, 4097)))
                .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.code").value("FILE413_01"));
    }

    @Test
    void setsAndClearsAProfilePhotoAndKeepsItWhenTheFieldIsOmitted() throws Exception {
        String token = bearer("photofan");
        JsonNode data = uploaded(token, new MockMultipartFile("file", "photo.png", "image/png", png()));
        long fileId = data.path("fileId").asLong();
        String url = data.path("url").asText();
        mvc.perform(patch(MY_PROFILE).header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"profileImageFileId\":" + fileId + "}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.profileImageUrl").value(url));
        mvc.perform(patch(MY_PROFILE).header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nickname":"changed"}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.profileImageUrl").value(url));
        mvc.perform(get(MY_PROFILE).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.profileImageUrl").value(url));
        mvc.perform(patch(MY_PROFILE).header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"profileImageFileId":null}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.profileImageUrl").value(nullValue()));
        mvc.perform(get(MY_PROFILE).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.profileImageUrl").value(nullValue()));
    }

    @Test
    void rejectsAnotherMembersImageAndRollsBackOtherChanges() throws Exception {
        String uploader = bearer("picowner");
        String other = bearer("picother");
        long fileId = uploaded(uploader, new MockMultipartFile("file", "photo.png", "image/png", png()))
                .path("fileId").asLong();
        mvc.perform(patch(MY_PROFILE).header("Authorization", other).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"profileImageFileId\":" + fileId + ",\"nickname\":\"blocked\"}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("FILE404_01"));
        mvc.perform(get(MY_PROFILE).header("Authorization", other))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.nickname").value("picother"))
                .andExpect(jsonPath("$.data.profileImageUrl").value(nullValue()));
    }

    @Test
    void allowsArtistsToUploadImagesForTheirProfileAndProjects() throws Exception {
        Member artist = Member.createLocal("imageartist@example.com", "unused", "imageartist", "KR", "ko");
        artist.configureSignup(MemberType.ARTIST, null);
        artist.updateArtistStatus(ArtistStatus.APPROVED);
        String access = "Bearer " + sessions.create(members.saveAndFlush(artist)).accessToken();
        String fanAccess = bearer("artistuploadfan");
        MockMultipartFile picture = new MockMultipartFile("file", "photo.png", "image/png", png());
        for (String purpose : new String[]{"ARTIST_PROFILE_IMAGE", "ARTIST_COVER_IMAGE", "PROJECT_IMAGE"}) {
            String response = mvc.perform(multipart(FILES).file(picture).param("purpose", purpose)
                            .header("Authorization", access))
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
            String url = json.readTree(response).path("data").path("url").asText();
            mvc.perform(get(URI.create(url).getPath())).andExpect(status().isOk());
            mvc.perform(multipart(FILES).file(picture).param("purpose", purpose).header("Authorization", fanAccess))
                    .andExpect(status().isForbidden());
        }
    }

    private JsonNode uploaded(String token, MockMultipartFile file) throws Exception {
        String response = upload(token, file).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response).path("data");
    }

    private ResultActions upload(String token, MockMultipartFile file) throws Exception {
        return mvc.perform(multipart(FILES).file(file).param("purpose", "PROFILE_IMAGE")
                .header("Authorization", token));
    }

    private String bearer(String nickname) {
        Member member = members.saveAndFlush(Member.createLocal(nickname + "@example.com", "unused", nickname, "KR", "ko"));
        return "Bearer " + sessions.create(member).accessToken();
    }

    private byte[] png() throws Exception {
        return png(2, 2);
    }

    private byte[] png(int width, int height) throws Exception {
        BufferedImage picture = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(picture, "png", bytes);
        return bytes.toByteArray();
    }
}
