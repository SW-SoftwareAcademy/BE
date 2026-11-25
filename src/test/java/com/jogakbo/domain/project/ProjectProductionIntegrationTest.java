package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProjectProductionIntegrationTest extends ProjectLifecycleTestSupport {
    @TempDir static Path uploads;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("app.files.storage-directory", () -> uploads.toString());
    }

    @Test
    void startsProductionOnlyForTheFirstParticipantNoticeAndRecordsSampleOnce() throws Exception {
        long id = saveProject("PAYMENT", 0);
        String owner = owner(id);
        String other = owner(saveProject("RECRUITING", 0));
        var fan = saveMember(MemberType.FAN);
        String fanToken = bearer(fan);
        destination(id, "JP", 1);
        long ticketId = paidTicket(id, fan, "JP", 1, "DEPARTURE_PENDING");
        var unpaid = saveMember(MemberType.FAN);
        String unpaidToken = bearer(unpaid);
        ticketWithPayment(id, unpaid, "JP", 2, "PRODUCTION", "WAITING");
        jdbc.update("UPDATE projects SET payment_completed_at = ?, payment_deadline = ? WHERE id = ?",
                CREATED_AT, CREATED_AT.plusHours(48), id);

        var general = Map.of("content", "일반 소식", "linkType", "PROJECT", "linkedProjectId", id);
        var notice = Map.of("content", "제작을 시작했어요", "linkType", "PROJECT", "linkedProjectId", id,
                "notifyParticipants", true);
        mvc.perform(postJson(owner, general)).andExpect(status().isCreated());
        mvc.perform(get("/api/v1/artists/me/projects/{id}", id).header("Authorization", owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PAYMENT"));
        mvc.perform(postJson(other, notice)).andExpect(status().isNotFound());
        mvc.perform(postJson(owner, notice)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.notifiedCount").value(1));
        mvc.perform(get("/api/v1/participations/{id}", ticketId).header("Authorization", fanToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PRODUCTION"));
        long photo = upload(owner);
        var sample = Map.of("content", "샘플 사진", "linkType", "PROJECT", "linkedProjectId", id,
                "productionMilestone", "SAMPLE_COMPLETED", "imageFileIds", List.of(photo));
        mvc.perform(postJson(owner, sample)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.notifiedCount").value(1));
        mvc.perform(postJson(owner, sample)).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/artists/me/projects/{id}", id).header("Authorization", owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.production.canShip").value(false))
                .andExpect(jsonPath("$.data.production.sampleCompletedAt").isNotEmpty());
        mvc.perform(updateStatus(owner, id, "COMPLETE_PRODUCTION", version(id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.displayState").value("PRODUCTION_COMPLETE"))
                .andExpect(jsonPath("$.data.production.canShip").value(true));
        mvc.perform(get("/api/v1/participations/{id}", ticketId).header("Authorization", fanToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.latestProjectUpdate.content").value("샘플 사진"))
                .andExpect(jsonPath("$.data.latestProjectUpdate.imageUrls.length()").value(1));
        mvc.perform(get("/api/v1/notifications").header("Authorization", unpaidToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content").isEmpty());
    }

    @Test
    void exposesMilestonesOnlyToPaidFansAndControlsProductionWithOwnerActions() throws Exception {
        long id = saveProject("PAYMENT", 0);
        String owner = owner(id);
        String paidFan = bearer(savePaidFan(id));
        String unpaidFan = bearer(saveMember(MemberType.FAN));
        destination(id, "JP", 1);
        jdbc.update("UPDATE projects SET payment_completed_at = ?, payment_deadline = ? WHERE id = ?",
                CREATED_AT, CREATED_AT.plusHours(48), id);

        mvc.perform(get(PROJECTS + "/{id}", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CLOSED"));
        mvc.perform(get(PROJECTS + "/{id}", id).header("Authorization", unpaidFan)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CLOSED"));
        mvc.perform(get(PROJECTS + "/{id}", id).header("Authorization", paidFan)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PAYMENT_COMPLETE"));
        mvc.perform(get(PROJECTS).param("status", "CLOSED").header("Authorization", paidFan))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].status").value("PAYMENT_COMPLETE"));

        long initialVersion = version(id);
        mvc.perform(updateStatus(unpaidFan, id, "START_PRODUCTION", initialVersion)).andExpect(status().isForbidden());
        mvc.perform(updateStatus(owner, id, "COMPLETE_PRODUCTION", initialVersion)).andExpect(status().isConflict());
        mvc.perform(updateStatus(owner, id, "START_PRODUCTION", initialVersion))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayState").value("PRODUCTION"));
        mvc.perform(updateStatus(owner, id, "COMPLETE_PRODUCTION", initialVersion)).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/participations/me").header("Authorization", paidFan))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].displayState").value("DEPARTURE_PENDING"))
                .andExpect(jsonPath("$.data.counts.DEPARTURE_PENDING").value(1))
                .andExpect(jsonPath("$.data.counts.DEPARTED").value(0));
        mvc.perform(updateStatus(owner, id, "COMPLETE_PRODUCTION", version(id)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayState").value("PRODUCTION_COMPLETE"));
        mvc.perform(get(PROJECTS + "/{id}", id).header("Authorization", paidFan))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PRODUCTION_COMPLETE"));
        mvc.perform(get("/api/v1/participations/me").param("status", "DEPARTED").header("Authorization", paidFan))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].displayState").value("DEPARTED"))
                .andExpect(jsonPath("$.data.counts.DEPARTURE_PENDING").value(0))
                .andExpect(jsonPath("$.data.counts.DEPARTED").value(1))
                .andExpect(jsonPath("$.data.counts.total").value(1));
        mvc.perform(get("/api/v1/participations/me").param("status", "DEPARTURE_PENDING").header("Authorization", paidFan))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty())
                .andExpect(jsonPath("$.data.counts.DEPARTED").value(1));
    }

    private com.jogakbo.domain.member.entity.Member savePaidFan(long projectId) {
        var fan = saveMember(MemberType.FAN);
        paidTicket(projectId, fan, "JP", 1, "DEPARTURE_PENDING");
        return fan;
    }

    private long upload(String owner) throws Exception {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", bytes);
        var file = new MockMultipartFile("file", "sample.png", "image/png", bytes.toByteArray());
        var response = mvc.perform(multipart("/api/v1/files").file(file).param("purpose", "POST_IMAGE")
                        .header("Authorization", owner)).andExpect(status().isCreated()).andReturn();
        return json.readTree(response.getResponse().getContentAsString()).at("/data/fileId").asLong();
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder postJson(String owner, Object body) throws Exception {
        return post("/api/v1/posts").header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body));
    }
}
