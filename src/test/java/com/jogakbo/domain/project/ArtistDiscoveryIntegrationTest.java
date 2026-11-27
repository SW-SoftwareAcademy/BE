package com.jogakbo.domain.project;

import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.post.entity.ArtistPost;
import com.jogakbo.domain.post.repository.ArtistPostRepository;
import com.jogakbo.domain.survey.entity.Survey;
import com.jogakbo.domain.survey.repository.SurveyRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.Map;
import java.util.HashMap;
import java.time.LocalDate;
import java.io.ByteArrayOutputStream;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ArtistDiscoveryIntegrationTest extends ProjectLifecycleTestSupport {
    private static final String ARTISTS = "/api/v1/artists";
    private static final String BOATS = ARTISTS + "/{id}/boats";
    private static final String FOLLOWINGS = "/api/v1/members/me/followings";
    @Autowired ArtistRepository artists;
    @Autowired ArtistPostRepository posts;
    @Autowired SurveyRepository surveys;

    @Test
    void combinesFiltersAndPaginatesRealProjectCountsWithoutDuplicatingArtists() throws Exception {
        String term = unique();
        long first = artist(term + "A", "ILLUSTRATION");
        long second = artist(term + "B", "WEBTOON");
        artist(term + "C", "CHARACTER");
        project(first, "제작", "POSTCARD", "PRODUCTION", 6);
        jdbc.update("UPDATE projects SET goods_type='STICKER' WHERE artist_id=?", second);
        mvc.perform(get(ARTISTS).param("keyword",term).param("genres","ILLUSTRATION,WEBTOON")
                        .param("activityStatuses","HAS_ACTIVE_PROJECT").param("goodsTypes","KEYRING,STICKER")
                        .param("sort","ACTIVE_PROJECTS").param("size","1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pageInfo.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].artistId").value(first))
                .andExpect(jsonPath("$.data.content[0].activeProjectCount").value(2));
        mvc.perform(get(ARTISTS).param("keyword",term).param("genres","ILLUSTRATION,WEBTOON")
                        .param("goodsTypes","KEYRING,STICKER").param("sort","ACTIVE_PROJECTS")
                        .param("size","1").param("page","1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].artistId").value(second));
        mvc.perform(get(ARTISTS).param("keyword",term).param("genres","ILLUSTRATION").param("goodsTypes","STICKER"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content").isEmpty());
    }

    @Test
    void filtersDepartureAndApprovalRecencyAndExcludesHiddenFutureAndFailurePendingActivity() throws Exception {
        String term=unique();
        long soon=artist(term+"A",null);
        long newOnly=artist(term+"B",null);
        long old=artist(term+"C",null);
        jdbc.update("UPDATE projects SET funding_end_at=? WHERE artist_id in (?,?)",LocalDateTime.now().plusDays(8),newOnly,old);
        jdbc.update("UPDATE artists SET verified_at=? WHERE id=?",LocalDateTime.now().minusDays(2),newOnly);
        project(old,"내려감","KEYRING","TAKEN_DOWN",1);
        project(old,"발송","KEYRING","SHIPPED",1);
        long future=project(old,"미발행","KEYRING","RECRUITING",2);
        jdbc.update("UPDATE projects SET funding_start_at=? WHERE id=?",LocalDateTime.now().plusDays(1),future);
        long pending=project(old,"결정 대기","KEYRING","RECRUITING",1);
        jdbc.update("UPDATE projects SET failure_decision_pending_at=? WHERE id=?",LocalDateTime.now(),pending);
        mvc.perform(get(ARTISTS).param("keyword",term).param("activityStatuses","DEPARTING_SOON,NEW_ARTIST"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pageInfo.totalElements").value(2));
        mvc.perform(get(ARTISTS).param("keyword",term+"C")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].activeProjectCount").value(1));
        jdbc.update("UPDATE projects SET funding_end_at=? WHERE artist_id=?",LocalDateTime.now().minusSeconds(1),soon);
        mvc.perform(get(ARTISTS).param("keyword",term).param("activityStatuses","DEPARTING_SOON"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content").isEmpty());
    }

    @Test
    void searchesPublishedWorksWithLiteralWildcardsAndUsesRealPreviewImages() throws Exception {
        String term=unique()+"%_";
        long owner=artist(unique(),null);
        posts.save(new ArtistPost(owner,term+" 단청",null,List.of("https://example.test/a.png","https://example.test/b.png")));
        posts.save(new ArtistPost(owner,"최근 작품",null,List.of("https://example.test/b.png","https://example.test/c.png")));
        // 기존 MySQL datetime(0)의 초 단위 반올림으로 다음 초에 저장되는 새 게시물도 포함합니다.
        jdbc.update("UPDATE posts SET created_at=? WHERE artist_id=?",
                LocalDateTime.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).plusSeconds(1),owner);
        mvc.perform(get(ARTISTS).param("keyword",term)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].artistId").value(owner))
                .andExpect(jsonPath("$.data.content[0].previewImageUrls.length()").value(3));
        for(int i=0;i<3;i++)posts.save(new ArtistPost(owner,"이미지 없는 소식",null,List.of()));
        mvc.perform(get(ARTISTS).param("keyword",term)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].previewImageUrls.length()").value(3));
        String title=unique();
        project(owner,title,"KEYRING","RECRUITING",4);
        mvc.perform(get(ARTISTS).param("keyword",title)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].artistId").value(owner));
        String hidden=unique();
        project(owner,hidden,"KEYRING","TAKEN_DOWN",1);
        mvc.perform(get(ARTISTS).param("keyword",hidden)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty());
        String scheduled=unique();
        long futurePost=posts.save(new ArtistPost(owner,scheduled,null,List.of("https://example.test/future.png"))).getId();
        jdbc.update("UPDATE posts SET created_at=? WHERE id=?",LocalDateTime.now().plusDays(1),futurePost);
        mvc.perform(get(ARTISTS).param("keyword",scheduled)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty());
    }

    @Test
    void pagesMixedBoatsAndIncludesOnlyTheAuthenticatedFansResponseAndTicket() throws Exception {
        long owner=artist(unique(),null);
        long project=jdbc.queryForObject("SELECT id FROM projects WHERE artist_id=?",Long.class,owner);
        long survey=survey(owner,3);
        Member fan=saveMember(MemberType.FAN);
        Member other=saveMember(MemberType.FAN);
        long ticket=ticketWithPayment(project,fan,"JP",19,"BOARDING","WAITING");
        ticketWithPayment(project,other,"JP",20,"BOARDING","WAITING");
        response(survey,fan,2);
        response(survey,other,3);
        mvc.perform(get(BOATS,owner).param("size","1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].type").value("PROJECT"))
                .andExpect(jsonPath("$.data.content[0].myParticipation").isEmpty());
        mvc.perform(get(BOATS,owner).param("size","1").param("page","1").header("Authorization",bearer(fan)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].surveyId").value(survey))
                .andExpect(jsonPath("$.data.content[0].respondentCount").value(2))
                .andExpect(jsonPath("$.data.content[0].requestedQuantity").value(5))
                .andExpect(jsonPath("$.data.content[0].estimatedUnitPrice").value(8000))
                .andExpect(jsonPath("$.data.content[0].myResponseQuantity").value(2));
        mvc.perform(get(BOATS,owner).param("status","UPCOMING").param("memberId",other.getId().toString())
                        .header("Authorization",bearer(fan))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].myParticipation.participationId").value(ticket))
                .andExpect(jsonPath("$.data.content[0].myParticipation.boardingNumber").value(19))
                .andExpect(jsonPath("$.data.content[0].shipCountryCodes[0]").value("JP"));
        mvc.perform(get(BOATS,owner).header("Authorization",bearer(other)).param("status","SURVEY"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].myResponseQuantity").value(3));
    }

    @Test
    void mapsLifecycleChipsIncludesFailedPastBoatsAndHidesUnpublishedRows() throws Exception {
        long owner=artist(unique(),null);
        project(owner,"결제","KEYRING","PAYMENT",2);
        long paid=project(owner,"결제 완료","KEYRING","PAYMENT",2);
        jdbc.update("UPDATE projects SET payment_completed_at=? WHERE id=?",LocalDateTime.now(),paid);
        project(owner,"제작","KEYRING","PRODUCTION",2);
        project(owner,"발송","KEYRING","SHIPPED",2);
        project(owner,"실패","KEYRING","FAILED",2);
        project(owner,"비공개","KEYRING","TAKEN_DOWN",2);
        long future=project(owner,"미발행","KEYRING","RECRUITING",4);
        jdbc.update("UPDATE projects SET funding_start_at=? WHERE id=?",LocalDateTime.now().plusDays(1),future);
        survey(owner,-1);
        for(String chip:List.of("UPCOMING","SAILING","COMPLETED")){
            mvc.perform(get(BOATS,owner).param("status",chip)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.pageInfo.totalElements").value(2));
        }
        mvc.perform(get(BOATS,owner)).andExpect(status().isOk()).andExpect(jsonPath("$.data.pageInfo.totalElements").value(6));
        mvc.perform(get(BOATS,owner).param("status","SURVEY")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty());
    }

    @Test
    void returnsWaitingNumberWithoutLeakingAnotherFansTicket() throws Exception {
        long owner=artist(unique(),null);
        long project=jdbc.queryForObject("SELECT id FROM projects WHERE artist_id=?",Long.class,owner);
        Member fan=saveMember(MemberType.FAN);
        long ticket=ticketWithPayment(project,fan,"JP",7,"WAITING","WAITING");
        jdbc.update("UPDATE participations SET participation_type='WAITING',boarding_number=null,waiting_number=3 WHERE id=?",ticket);
        mvc.perform(get(BOATS,owner).header("Authorization",bearer(fan))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].unitPrice").value(10500))
                .andExpect(jsonPath("$.data.content[0].displayUnitPrice.currency").value("KRW"))
                .andExpect(jsonPath("$.data.content[0].myParticipation.boardingNumber").isEmpty())
                .andExpect(jsonPath("$.data.content[0].myParticipation.waitingNumber").value(3));
    }

    @Test
    void blocksPrivateArtistsInvalidParametersAndUnauthenticatedPrivateRoutes() throws Exception {
        long owner=artist(unique(),null);
        long hidden=artist(unique(),null);
        jdbc.update("UPDATE members SET artist_status='PENDING' WHERE id=(SELECT member_id FROM artists WHERE id=?)",hidden);
        mvc.perform(get(BOATS,hidden)).andExpect(status().isNotFound());
        mvc.perform(get(BOATS,Long.MAX_VALUE)).andExpect(status().isNotFound());
        mvc.perform(get(BOATS,0)).andExpect(status().isBadRequest());
        for(String value:List.of("UNKNOWN","","survey"))mvc.perform(get(BOATS,owner).param("status",value)).andExpect(status().isBadRequest());
        mvc.perform(get(BOATS,owner).param("size","101")).andExpect(status().isBadRequest());
        mvc.perform(get(BOATS,owner).param("page","-1")).andExpect(status().isBadRequest());
        mvc.perform(get(BOATS,owner).param("page","3")).andExpect(status().isOk()).andExpect(jsonPath("$.data.content").isEmpty());
        mvc.perform(get(BOATS,owner).header("Authorization","Bearer invalid")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].myParticipation").isEmpty());
        mvc.perform(get(FOLLOWINGS).header("Authorization","Bearer invalid")).andExpect(status().isUnauthorized());
        mvc.perform(post(BOATS,owner)).andExpect(status().isUnauthorized());
        mvc.perform(get(FOLLOWINGS)).andExpect(status().isUnauthorized());
        mvc.perform(get(FOLLOWINGS).header("Authorization",bearer(saveMember(MemberType.ARTIST)))).andExpect(status().isForbidden());
    }

    @Test
    void ordersFollowingsByNewsAndPreservesNotificationAndExistingCheckState() throws Exception {
        Member fan=saveMember(MemberType.FAN);
        Member other=saveMember(MemberType.FAN);
        long older=artist(unique(),null);
        long newer=artist(unique(),null);
        follow(fan,older,LocalDateTime.now().minusDays(5),LocalDateTime.now().minusDays(3));
        follow(fan,newer,LocalDateTime.now().minusDays(1),null);
        posts.save(new ArtistPost(older,"새 소식",null,List.of()));
        mvc.perform(get(FOLLOWINGS).header("Authorization",bearer(fan)).param("size","1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].artistId").value(older))
                .andExpect(jsonPath("$.data.content[0].hasNewPost").value(true))
                .andExpect(jsonPath("$.data.content[0].activeProjectCount").value(1))
                .andExpect(jsonPath("$.data.content[0].notificationEnabled").value(false))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(2));
        assertThat(jdbc.queryForObject("SELECT notify_new_project FROM artist_follows WHERE member_id=? AND artist_id=?",
                Boolean.class,fan.getId(),older)).isFalse();
        assertThat(jdbc.queryForObject("SELECT last_checked_at FROM artist_follows WHERE member_id=? AND artist_id=?",
                LocalDateTime.class,fan.getId(),older)).isBefore(LocalDateTime.now().minusDays(2));
        jdbc.update("UPDATE artist_follows SET last_checked_at=(SELECT max(created_at) FROM posts WHERE artist_id=?) WHERE member_id=? AND artist_id=?",
                older,fan.getId(),older);
        mvc.perform(get(FOLLOWINGS).header("Authorization",bearer(fan)).param("size","1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].hasNewPost").value(false));
        mvc.perform(get(FOLLOWINGS).header("Authorization",bearer(other)).param("memberId",fan.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content").isEmpty());
    }

    @Test
    void documentsOptionalAuthenticationAndBothBoatCardVariants() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/artists/{artistId}/boats'].get.security[0]").isEmpty())
                .andExpect(jsonPath("$.paths['/api/v1/artists/{artistId}/boats'].get.responses['404']").exists())
                .andExpect(jsonPath("$.components.schemas.ArtistSurveyBoat.properties.myResponseQuantity").exists())
                .andExpect(jsonPath("$.components.schemas.ArtistProjectBoat.properties.myParticipation").exists())
                .andExpect(jsonPath("$.paths['/api/v1/artists'].get.responses['503']").doesNotHaveJsonPath());
    }

    @Test
    void publishesOptionalSurveyDescriptionAndKeepsRegistrationRetriesCompatible() throws Exception {
        long artist=artist(unique(),null);
        long project=jdbc.queryForObject("SELECT id FROM projects WHERE artist_id=?",Long.class,artist);
        String token=owner(project);
        long image=upload(token);
        Map<String,Object> body=new HashMap<>(Map.of("title","소개 문구가 있는 수요조사","goodsType","KEYRING",
                "imageFileIds",List.of(image),"priceTiers",List.of(Map.of("minQuantity",1,"unitPrice",10000)),
                "deadline",LocalDate.now().plusDays(3).toString(),"goalAmount",300000));
        body.put("description","  단청을 키링으로 만들어요\n원하는 수량을 알려 주세요  ");
        String key=unique();
        var result=mvc.perform(post("/api/v1/surveys").header("Authorization",token).header("Idempotency-Key",key)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isCreated()).andReturn();
        long survey=json.readTree(result.getResponse().getContentAsString()).at("/data/surveyId").asLong();
        mvc.perform(post("/api/v1/surveys").header("Authorization",token).header("Idempotency-Key",key)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.surveyId").value(survey));
        // Description/idempotency are the subject here; do not depend on the creation-time cutoff boundary.
        // Match the published survey fixture helper below, including DB timestamp precision differences.
        jdbc.update("UPDATE surveys SET created_at=? WHERE id=?",LocalDateTime.now().minusSeconds(2),survey);
        mvc.perform(get(BOATS,artist).param("status","SURVEY")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].description").value("단청을 키링으로 만들어요\n원하는 수량을 알려 주세요"));
        body.put("description","다른 문구");
        mvc.perform(post("/api/v1/surveys").header("Authorization",token).header("Idempotency-Key",key)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body))).andExpect(status().isConflict());
        body.remove("description");
        var registration=json.readValue(json.writeValueAsString(body),com.jogakbo.domain.survey.dto.SurveyRegistration.class);
        assertThat(json.writeValueAsString(registration)).doesNotContain("description");
        mvc.perform(post("/api/v1/surveys").header("Authorization",token)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body))).andExpect(status().isCreated());
    }

    @Test
    void marksOnlyTheViewersFirstPageAsCheckedAndDoesNotMoveTheTimestampBackwards() throws Exception {
        long artist=artist(unique(),null);
        Member fan=saveMember(MemberType.FAN);
        Member other=saveMember(MemberType.FAN);
        follow(fan,artist,LocalDateTime.now().minusDays(5),LocalDateTime.now().minusDays(3));
        follow(other,artist,LocalDateTime.now().minusDays(5),LocalDateTime.now().minusDays(3));
        long post=posts.save(new ArtistPost(artist,"열람할 소식",null,List.of())).getId();
        mvc.perform(get("/api/v1/artists/{id}/posts",artist)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/artists/{id}/posts",artist).header("Authorization",bearer(fan)).param("page","1"))
                .andExpect(status().isOk());
        mvc.perform(get(FOLLOWINGS).header("Authorization",bearer(fan))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].hasNewPost").value(true));
        mvc.perform(get("/api/v1/artists/{id}/posts",artist).header("Authorization",bearer(other))).andExpect(status().isOk());
        mvc.perform(get(FOLLOWINGS).header("Authorization",bearer(fan))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].hasNewPost").value(true));
        mvc.perform(get("/api/v1/artists/{id}/posts",artist).header("Authorization",bearer(fan))).andExpect(status().isOk());
        mvc.perform(get(FOLLOWINGS).header("Authorization",bearer(fan))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].hasNewPost").value(false));
        var checked=jdbc.queryForObject("SELECT last_checked_at FROM artist_follows WHERE member_id=? AND artist_id=?",
                LocalDateTime.class,fan.getId(),artist);
        jdbc.update("UPDATE posts SET created_at=? WHERE id=?",LocalDateTime.now().minusDays(10),post);
        mvc.perform(get("/api/v1/artists/{id}/posts",artist).header("Authorization",bearer(fan))).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT last_checked_at FROM artist_follows WHERE member_id=? AND artist_id=?",
                LocalDateTime.class,fan.getId(),artist)).isEqualTo(checked);
    }

    private long upload(String token) throws Exception {
        var bytes=new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1,1,BufferedImage.TYPE_INT_RGB),"png",bytes);
        var file=new MockMultipartFile("file","fixture.png","image/png",bytes.toByteArray());
        var result=mvc.perform(multipart("/api/v1/files").file(file).param("purpose","PROJECT_IMAGE")
                        .header("Authorization",token)).andExpect(status().isCreated()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).at("/data/fileId").asLong();
    }

    private String unique(){return UUID.randomUUID().toString().substring(0,10);}

    private long artist(String name,String genre){
        long project=saveProject("RECRUITING",0);
        long artist=jdbc.queryForObject("SELECT artist_id FROM projects WHERE id=?",Long.class,project);
        jdbc.update("UPDATE artists SET artist_name=?,genres=?,created_at=?,verified_at=null WHERE id=?",name,genre,LocalDateTime.now().minusDays(60),artist);
        jdbc.update("UPDATE projects SET funding_start_at=?,funding_end_at=? WHERE id=?",LocalDateTime.now().minusDays(2),LocalDateTime.now().plusDays(2),project);
        destination(project,"JP",12);
        return artist;
    }

    private long project(long owner,String title,String goods,String status,int days){
        jdbc.update("""
                INSERT INTO projects(artist_id,title,goods_type,status,goal_quantity,current_quantity,price_tiers,
                funding_start_at,funding_end_at,duties_included,like_count,created_at,updated_at)
                VALUES(?,?,?,?,30,12,%s,?,?,true,0,?,?)
                """.formatted(jsonParameter()),owner,title,goods,status,"[{\"fromQuantity\":1,\"unitPrice\":10000}]",
                LocalDateTime.now().minusDays(2),LocalDateTime.now().plusDays(days),LocalDateTime.now(),LocalDateTime.now());
        return jdbc.queryForObject("SELECT max(id) FROM projects WHERE artist_id=?",Long.class,owner);
    }

    private long survey(long owner,int days){
        long id=surveys.save(Survey.open(artists.findById(owner).orElseThrow(),"수요조사","KEYRING",List.of(),
                List.of(new Survey.PriceTier(1,10000),new Survey.PriceTier(5,8000)),5,300000,
                LocalDateTime.now().plusDays(days),unique(),unique())).getId();
        // Published fixtures must precede the query cutoff even when the DB rounds timestamp precision.
        jdbc.update("UPDATE surveys SET created_at=? WHERE id=?",LocalDateTime.now().minusSeconds(2),id);
        return id;
    }

    private void response(long survey,Member fan,int quantity){
        jdbc.update("INSERT INTO survey_responses(survey_id,member_id,country_code,quantity,responded_at) VALUES(?,?,'JP',?,?)",
                survey,fan.getId(),quantity,LocalDateTime.now());
    }

    private void follow(Member fan,long artist,LocalDateTime created,LocalDateTime checked){
        jdbc.update("""
                INSERT INTO artist_follows(member_id,artist_id,notify_new_project,notify_production_update,created_at,last_checked_at)
                VALUES(?,?,false,false,?,?)
                """,fan.getId(),artist,created,checked);
    }
}
