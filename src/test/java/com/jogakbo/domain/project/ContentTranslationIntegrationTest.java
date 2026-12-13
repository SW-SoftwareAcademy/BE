package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.*;
import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.post.entity.ArtistPost;
import com.jogakbo.domain.post.repository.ArtistPostRepository;
import com.jogakbo.domain.translation.ai.TranslationEngine;
import com.jogakbo.domain.translation.dto.TranslationBlock;
import com.jogakbo.domain.translation.service.*;
import com.jogakbo.domain.translation.repository.TranslationStore;
import org.junit.jupiter.api.*;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Import(ContentTranslationIntegrationTest.Fakes.class)
@TestPropertySource(properties={"translation.enabled=true","translation.delay-ms=86400000","translation.retry-seconds=0",
        "spring.datasource.url=${PROJECT_FEATURE_TEST_DB_URL:jdbc:h2:mem:translation_features;MODE=MySQL;DB_CLOSE_DELAY=-1}"})
class ContentTranslationIntegrationTest extends ProjectLifecycleTestSupport {
    @Autowired TranslationQueue queue;
    @Autowired TranslationWorker worker;
    @Autowired TranslationQuery query;
    @Autowired TranslationSources sources;
    @Autowired TranslationStore store;
    @Autowired TranslationProperties config;
    @Autowired Fake engine;
    @Autowired ArtistRepository artists;
    @Autowired ArtistPostRepository posts;
    @Autowired PlatformTransactionManager manager;
    @Autowired @Qualifier("translationExecutor") ThreadPoolTaskExecutor translationExecutor;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean org.springframework.jdbc.core.JdbcTemplate countedJdbc;
    @TestConfiguration static class Fakes { @Bean @Primary Fake fake() { return new Fake(); } }
    static class Fake implements TranslationEngine {
        AtomicInteger calls=new AtomicInteger(); boolean fail; Runnable during=()->{};
        CountDownLatch entered,release;
        public String model() { return "fixture-engine"; }
        public String translate(String language,Map<String,String> fields) {
            calls.incrementAndGet(); during.run();
            try { if(entered!=null) { entered.countDown(); if(!release.await(5,TimeUnit.SECONDS)) throw new IllegalStateException(); }
                if(fail) throw new IllegalStateException();
                Map<String,String> result=new TreeMap<>(),langs=new TreeMap<>();
                fields.forEach((key,value)->{result.put(key,language+" "+value); langs.put(key,Optional.ofNullable(TranslationSource.detect(value)).orElse("other"));});
                return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(Map.of("fields",result,"sourceLanguages",langs));
            } catch(Exception e) { throw new IllegalStateException(); }
        }
    }
    @BeforeEach void reset() throws Exception {
        awaitTranslationQueue();
        config.setEnabled(true); config.setDailyCalls(100); config.setMaxCharacters(5000); config.getTargets().clear();
        config.setRetrySeconds(0); config.setMaxAttempts(3); engine.calls.set(0); engine.fail=false;
        engine.during=()->{}; engine.entered=null; engine.release=null;
        jdbc.update("DELETE FROM content_translations"); jdbc.update("DELETE FROM translation_daily_usage");
    }
    @AfterEach void restore() throws Exception {
        awaitTranslationQueue();
        config.setEnabled(true);
    }
    private void awaitTranslationQueue() throws Exception {
        // The single-thread executor finishes earlier queue transactions before this barrier.
        translationExecutor.submit(() -> {}).get(10,TimeUnit.SECONDS);
    }
    long artistFor(long project) { return jdbc.queryForObject("select artist_id from projects where id=?",Long.class,project); }
    TranslationBlock block(String type,long id,String lang) { return query.read(List.of(sources.load(type,id)),lang).getFirst(); }
    @Test void allSixTargetsAndAllSeventeenFields() {
        long project=saveProject("RECRUITING",0),artist=artistFor(project); Member fan=saveMember(MemberType.FAN);
        jdbc.update("update projects set goods_summary='굿즈 요약',k_story='한국 이야기',goods_size='크기 10 cm',goods_material='소재 20 g',goods_composition='구성 2개' where id=?",project);
        jdbc.update("update artists set introduction='작가 소개',worldview='세계관 소개' where id=?",artist);
        jdbc.update("insert into surveys (artist_id,title,description,artist_message,spec_description,ship_note,goods_type,survey_type,status,version,cancellation_notified_count,goal_amount,deadline,created_at,updated_at) values (?,'제목','설명','안내','사양 10 cm','배송 12일','KEYRING','NORMAL','OPEN',0,0,300000,?,?,?)",artist,CREATED_AT.plusDays(50),CREATED_AT,CREATED_AT);
        long survey=jdbc.queryForObject("select max(id) from surveys where artist_id=?",Long.class,artist);
        jdbc.update("insert into posts (artist_id,content,like_count,hidden,created_at,updated_at) values (?,'게시물 내용',0,false,?,?)",artist,CREATED_AT,CREATED_AT);
        long post=jdbc.queryForObject("select max(id) from posts where artist_id=?",Long.class,artist);
        long ticket=paidTicket(project,fan,"JP",1,"PRODUCTION");
        jdbc.update("insert into reviews (participation_id,goods_rating,schedule_rating,communication_rating,content,helpful_count,hidden,created_at) values (?,'좋아요','좋아요','좋아요','후기 내용',0,false,?)",ticket,CREATED_AT);
        long review=jdbc.queryForObject("select id from reviews where participation_id=?",Long.class,ticket);
        jdbc.update("insert into project_inquiries (project_id,member_id,content,is_secret,status,answer_content,answered_at,created_at) values (?,?,'질문 내용',true,'ANSWERED','답변 내용',?,?)",project,fan.getId(),CREATED_AT,CREATED_AT);
        long inquiry=jdbc.queryForObject("select max(id) from project_inquiries where project_id=?",Long.class,project);
        var targets=Map.of("PROJECT",project,"SURVEY",survey,"ARTIST",artist,"POST",post,"REVIEW",review,"INQUIRY",inquiry);
        targets.forEach((type,id)->queue.enqueue(type,id));
        assertThat(jdbc.queryForObject("select count(*) from content_translations",Integer.class)).isEqualTo(51);
        assertThat(jdbc.queryForObject("select count(*) from content_translations where language_code='ko' and status='SKIPPED'",Integer.class)).isEqualTo(17);
        targets.forEach((type,id)->{worker.process(type,id,"en"); worker.process(type,id,"ja");});
        targets.forEach((type,id)->assertThat(block(type,id,"en").fields()).hasSize(TranslationSources.FIELDS.get(type).size()));
        assertThat(engine.calls.get()).isEqualTo(12);
    }
    @Test void changesDuringExternalCallDiscardOldHashAndRequeue() {
        long id=saveProject("RECRUITING",0); queue.enqueue("PROJECT",id);
        engine.during=()->jdbc.update("update projects set title='수정 원문' where id=?",id);
        worker.process("PROJECT",id,"en");
        assertThat(block("PROJECT",id,"en").status()).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("select source_hash from content_translations where target_type='PROJECT' and target_id=? and field_name='title' and language_code='en'",String.class,id))
                .isEqualTo(TranslationSource.hash("수정 원문"));
        engine.during=()->{}; worker.process("PROJECT",id,"en");
        assertThat(block("PROJECT",id,"en").fields()).containsEntry("title","en 수정 원문");
    }
    @Test void duplicateEventsAndRepeatedWorkAreIdempotent() {
        long id=saveProject("RECRUITING",0); queue.enqueue("PROJECT",id); queue.enqueue("PROJECT",id);
        worker.process("PROJECT",id,"en"); worker.process("PROJECT",id,"en"); queue.enqueue("PROJECT",id);
        assertThat(jdbc.queryForObject("select count(*) from content_translations where target_id=? and target_type='PROJECT'",Integer.class,id)).isEqualTo(3);
        assertThat(engine.calls.get()).isEqualTo(1);
    }
    @Test void engineFailureRetriesExhaustAndKeepsOriginal() throws Exception {
        long id=saveProject("RECRUITING",0); engine.fail=true; queue.enqueue("PROJECT",id);
        config.setRetrySeconds(60);
        worker.process("PROJECT",id,"en"); worker.process("PROJECT",id,"en");
        assertThat(engine.calls.get()).isEqualTo(1); // failed work is not immediately due
        for(int i=0;i<5;i++) {
            jdbc.update("update content_translations set updated_at=? where target_type='PROJECT' and target_id=? and language_code='en' and status='FAILED'",
                    TranslationStore.now().minusMinutes(2),id);
            worker.process("PROJECT",id,"en");
        }
        assertThat(engine.calls.get()).isEqualTo(3); assertThat(block("PROJECT",id,"en").status()).isEqualTo("UNAVAILABLE");
        mvc.perform(get(PROJECTS+"/{id}",id).param("lang","en")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("테스트 키링"))
                .andExpect(jsonPath("$.data.translation.status").value("UNAVAILABLE"));
    }
    @Test void disabledDoesNotPublishEnqueueOrCall() throws Exception {
        config.setEnabled(false); long id=saveProject("RECRUITING",0); queue.enqueue("PROJECT",id); worker.tick();
        mvc.perform(get(PROJECTS+"/{id}",id)).andExpect(status().isOk()).andExpect(jsonPath("$.data.translation.status").value("UNAVAILABLE"));
        assertThat(engine.calls.get()).isZero(); assertThat(jdbc.queryForObject("select count(*) from content_translations",Integer.class)).isZero();
    }
    @Test void queryLanguagePriorityAndFilCompatibility() throws Exception {
        long id=saveProject("RECRUITING",0); Member fan=saveMember(MemberType.FAN); fan.updatePreferredLanguage("fil"); members.saveAndFlush(fan);
        queue.enqueue("PROJECT",id); worker.process("PROJECT",id,"en");
        mvc.perform(get(PROJECTS+"/{id}",id).header("Authorization",bearer(fan))).andExpect(jsonPath("$.data.translation.language").value("en"));
        mvc.perform(get(PROJECTS+"/{id}",id).header("Authorization",bearer(fan)).param("lang","ja")).andExpect(jsonPath("$.data.translation.language").value("ja"));
        mvc.perform(get(PROJECTS+"/{id}",id)).andExpect(jsonPath("$.data.translation.language").value("ko")).andExpect(jsonPath("$.data.translation.status").value("NOT_NEEDED"));
        mvc.perform(get(PROJECTS+"/{id}",id).param("lang","de")).andExpect(status().isBadRequest());
    }
    @Test void hiddenAndSecretContentNeverExposesTranslation() throws Exception {
        long id=saveProject("RECRUITING",0); Member fan=saveMember(MemberType.FAN),other=saveMember(MemberType.FAN);
        jdbc.update("insert into project_inquiries(project_id,member_id,content,is_secret,status,created_at) values (?,?,'개인 질문',true,'WAITING',?)",id,fan.getId(),CREATED_AT);
        long inquiry=jdbc.queryForObject("select max(id) from project_inquiries where project_id=?",Long.class,id);
        queue.enqueue("INQUIRY",inquiry); worker.process("INQUIRY",inquiry,"en");
        mvc.perform(get(PROJECTS+"/{id}/inquiries",id).param("lang","en").header("Authorization",bearer(other)))
                .andExpect(jsonPath("$.data.content[0].translation").doesNotExist()).andExpect(jsonPath("$.data.content[0].content").isEmpty());
        mvc.perform(get(PROJECTS+"/{id}/inquiries",id).param("lang","en").header("Authorization",bearer(fan)))
                .andExpect(jsonPath("$.data.content[0].translation.fields.content").value("en 개인 질문"));
        jdbc.update("update projects set status='TAKEN_DOWN' where id=?",id);
        mvc.perform(get(PROJECTS+"/{id}",id).param("lang","en")).andExpect(jsonPath("$.data.translation").doesNotExist());
        assertThat(block("PROJECT",id,"en")).isNull();
    }
    @Test void jpaSavePublishesOnlyAfterCommitAndRollbackDoesNotQueue() throws Exception {
        long project=saveProject("RECRUITING",0),artist=artistFor(project);
        var tx=new TransactionTemplate(manager); final long[] post={0};
        tx.executeWithoutResult(s->{post[0]=posts.save(new ArtistPost(artist,"커밋한 글",null,List.of())).getId();
            assertThat(jdbc.queryForObject("select count(*) from content_translations where target_type='POST' and target_id=?",Integer.class,post[0])).isZero();});
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(System.nanoTime()<until && jdbc.queryForObject("select count(*) from content_translations where target_type='POST' and target_id=?",Integer.class,post[0])==0) Thread.sleep(20);
        assertThat(jdbc.queryForObject("select count(*) from content_translations where target_type='POST' and target_id=?",Integer.class,post[0])).isEqualTo(3);
        long[] rollback={0}; tx.executeWithoutResult(s->{rollback[0]=posts.save(new ArtistPost(artist,"롤백한 글",null,List.of())).getId(); s.setRollbackOnly();});
        assertThat(jdbc.queryForObject("select count(*) from content_translations where target_type='POST' and target_id=?",Integer.class,rollback[0])).isZero();
    }
    @Test void twoWorkersClaimOnlyOnceWithoutHoldingDatabaseTransactionAcrossEngine() throws Exception {
        long id=saveProject("RECRUITING",0); queue.enqueue("PROJECT",id);
        engine.entered=new CountDownLatch(1); engine.release=new CountDownLatch(1);
        var executor=Executors.newFixedThreadPool(2);
        try {
            var first=executor.submit(()->worker.process("PROJECT",id,"en")); assertThat(engine.entered.await(5,TimeUnit.SECONDS)).isTrue();
            executor.submit(()->worker.process("PROJECT",id,"en")).get(3,TimeUnit.SECONDS);
            assertThat(engine.calls.get()).isEqualTo(1); engine.release.countDown(); first.get(5,TimeUnit.SECONDS);
            assertThat(block("PROJECT",id,"en").status()).isEqualTo("DONE");
        } finally {engine.release.countDown(); executor.shutdownNow();}
    }
    @Test void sharedDailyCapAndPerFieldLimits() {
        long a=saveProject("RECRUITING",0),b=saveProject("RECRUITING",0); config.setDailyCalls(1);
        queue.enqueue("PROJECT",a); queue.enqueue("PROJECT",b); worker.process("PROJECT",a,"en"); worker.process("PROJECT",b,"en");
        assertThat(engine.calls.get()).isEqualTo(1); assertThat(block("PROJECT",b,"en").status()).isEqualTo("PENDING");
        config.getFieldLimits().put("project.title",1); long c=saveProject("RECRUITING",0); queue.enqueue("PROJECT",c);
        assertThat(block("PROJECT",c,"en").status()).isEqualTo("UNAVAILABLE"); config.getFieldLimits().clear();
    }
    @Test void partialFieldsAndStaleNeverReturnOldTranslation() {
        long id=saveProject("RECRUITING",0); jdbc.update("update projects set goods_size='크기 10 cm' where id=?",id);
        queue.enqueue("PROJECT",id); worker.process("PROJECT",id,"en");
        jdbc.update("update projects set goods_size='크기 20 cm' where id=?",id);
        var block=block("PROJECT",id,"en"); assertThat(block.status()).isEqualTo("DONE"); assertThat(block.fields()).containsOnlyKeys("title");
    }
    @Test void swaggerDocumentsOptionalTranslationAndMachineSourceContract() throws Exception {
        var api=json.readTree(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(api.path("components").path("schemas").path("ProjectDetailResponse").path("properties").has("translation")).isTrue();
        assertThat(api.path("components").path("schemas").path("TranslationBlock").path("description").asText()).contains("기계 번역","원문");
        assertThat(api.path("paths").path("/api/v1/projects/{projectId}").path("get").path("parameters").toString()).contains("lang","fil");
    }
    @Test void translationReadCountIsOneForOneAndOneHundredItems() {
        var all=new ArrayList<TranslationSource>();
        for(int i=0;i<100;i++) {long id=saveProject("RECRUITING",0); all.add(sources.load("PROJECT",id));}
        for(int size:List.of(1,100)) {
            org.mockito.Mockito.clearInvocations(countedJdbc);
            assertThat(store.read(all.subList(0,size),"en")).isEmpty();
            org.mockito.Mockito.verify(countedJdbc,org.mockito.Mockito.times(1)).query(
                    org.mockito.ArgumentMatchers.any(org.springframework.jdbc.core.PreparedStatementCreator.class),
                    org.mockito.ArgumentMatchers.any(org.springframework.jdbc.core.ResultSetExtractor.class));
        }
    }
    @Test void missingTranslationReturnsOriginalAndPending() throws Exception {
        long id=saveProject("RECRUITING",0);
        mvc.perform(get(PROJECTS+"/{id}",id).param("lang","en")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("테스트 키링")).andExpect(jsonPath("$.data.translation.status").value("PENDING"));
    }
    @Test void expiredLeaseRecoversAndExhaustedLeaseBecomesFailed() {
        long id=saveProject("RECRUITING",0); queue.enqueue("PROJECT",id);
        jdbc.update("update content_translations set failure_code='CLAIMED',engine='old-worker',attempt_count=1,updated_at=? where target_type='PROJECT' and target_id=? and language_code='en'",
                com.jogakbo.domain.translation.repository.TranslationStore.now().minusHours(1),id);
        worker.process("PROJECT",id,"en"); assertThat(block("PROJECT",id,"en").status()).isEqualTo("DONE");
        jdbc.update("update content_translations set status='PENDING',failure_code='CLAIMED',engine='crashed-worker',attempt_count=3,updated_at=? where target_type='PROJECT' and target_id=? and language_code='ja'",
                com.jogakbo.domain.translation.repository.TranslationStore.now().minusHours(1),id);
        worker.tick(); assertThat(block("PROJECT",id,"ja").status()).isEqualTo("UNAVAILABLE");
    }
    @Test void hiddenPostsReviewsAndSuspendedArtistsNeverExposeStoredTranslation() throws Exception {
        long project=saveProject("RECRUITING",0),artist=artistFor(project); Member fan=saveMember(MemberType.FAN);
        jdbc.update("insert into posts (artist_id,content,hidden,like_count,created_at,updated_at) values (?,'숨길 글',false,0,?,?)",artist,CREATED_AT,CREATED_AT);
        long post=jdbc.queryForObject("select max(id) from posts where artist_id=?",Long.class,artist);
        long ticket=paidTicket(project,fan,"JP",1,"PRODUCTION");
        jdbc.update("insert into reviews (participation_id,goods_rating,schedule_rating,communication_rating,content,helpful_count,hidden,created_at) values (?,'좋음','좋음','좋음','숨길 후기',0,false,?)",ticket,CREATED_AT);
        long review=jdbc.queryForObject("select id from reviews where participation_id=?",Long.class,ticket);
        queue.enqueue("POST",post); queue.enqueue("REVIEW",review); worker.process("POST",post,"en"); worker.process("REVIEW",review,"en");
        jdbc.update("update posts set hidden=true where id=?",post); jdbc.update("update reviews set hidden=true where id=?",review);
        assertThat(block("POST",post,"en")).isNull(); assertThat(block("REVIEW",review,"en")).isNull();
        mvc.perform(get("/api/v1/posts/{id}",post).param("lang","en")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/artists/{id}/reviews",artist).param("lang","en"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content").isEmpty());
        jdbc.update("update members set status='SUSPENDED' where id=(select member_id from artists where id=?)",artist);
        mvc.perform(get("/api/v1/artists/{id}",artist).param("lang","en")).andExpect(status().isNotFound());
        assertThat(block("PROJECT",project,"en")).isNull();
    }
    @Test void existingResponseIsUnchangedAfterRemovingTranslationBlocks() throws Exception {
        long id=saveProject("RECRUITING",0); config.setEnabled(false);
        var before=json.readTree(mvc.perform(get(PROJECTS+"/{id}",id)).andReturn().getResponse().getContentAsString());
        config.setEnabled(true); queue.enqueue("PROJECT",id); worker.process("PROJECT",id,"en");
        var after=json.readTree(mvc.perform(get(PROJECTS+"/{id}",id).param("lang","en")).andReturn().getResponse().getContentAsString());
        ((com.fasterxml.jackson.databind.node.ObjectNode)before.path("data")).remove("translation");
        ((com.fasterxml.jackson.databind.node.ObjectNode)after.path("data")).remove("translation");
        assertThat(after).isEqualTo(before);
    }
    @Test void disabledTargetsAndRemovedFieldsCannotStarveTheQueue() {
        long first=saveProject("RECRUITING",0),second=saveProject("RECRUITING",0);
        jdbc.update("update projects set goods_size='크기 10 cm' where id=?",first);
        queue.enqueue("PROJECT",first); queue.enqueue("PROJECT",second);
        jdbc.update("update projects set goods_size=null where id=?",first);
        worker.process("PROJECT",first,"en");
        assertThat(jdbc.queryForObject("select status from content_translations where target_type='PROJECT' and target_id=? and field_name='goodsSize' and language_code='en'",String.class,first)).isEqualTo("FAILED");
        config.getTargets().put("project",false);
        assertThat(store.candidates(config)).isEmpty();
        config.getTargets().clear(); worker.process("PROJECT",second,"en"); assertThat(block("PROJECT",second,"en").status()).isEqualTo("DONE");
    }
    Member artistMemberOf(long artist) {
        return members.findById(jdbc.queryForObject("select member_id from artists where id=?",Long.class,artist)).orElseThrow();
    }
    @Test void characterDescriptionsAreTranslatedButNamesAreNot() throws Exception {
        long id=artistFor(saveProject("RECRUITING",0));
        var tx=new TransactionTemplate(manager);
        tx.executeWithoutResult(s->{ var a=artists.findById(id).orElseThrow(); a.updateProfile(null,"작가 소개",null,
                List.of(new Artist.CharacterProfile("구름고래","아기 고래"),new Artist.CharacterProfile("별해파리",null),
                        new Artist.CharacterProfile("달토끼","떡을 찧는 토끼")),null,null,null,null); });
        awaitTranslationQueue(); queue.enqueue("ARTIST",id); worker.process("ARTIST",id,"en");
        mvc.perform(get("/api/v1/artists/{id}",id).param("lang","en")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.characters[0].description").value("아기 고래"))
                .andExpect(jsonPath("$.data.translation.status").value("DONE"))
                .andExpect(jsonPath("$.data.translation.fields.introduction").value("en 작가 소개"))
                .andExpect(jsonPath("$.data.translation.fields['characters.0.description']").value("en 아기 고래"))
                .andExpect(jsonPath("$.data.translation.fields['characters.2.description']").value("en 떡을 찧는 토끼"))
                .andExpect(jsonPath("$.data.translation.fields.length()").value(3));
    }
    @Test void goodsProposalsAreTranslatedOnlyForTheFanAndTheReceivingArtist() throws Exception {
        long artist=artistFor(saveProject("RECRUITING",0)); Member fan=saveMember(MemberType.FAN),owner=artistMemberOf(artist);
        jdbc.update("insert into goods_proposals (member_id,artist_id,goods_type,reference_text,message,status,version,created_at,updated_at) "
                +"values (?,?,'KEYRING','호랑이 그림','키링으로 만들어 주세요','SENT',0,?,?)",fan.getId(),artist,CREATED_AT,CREATED_AT);
        long proposal=jdbc.queryForObject("select max(id) from goods_proposals where artist_id=?",Long.class,artist);
        queue.enqueue("PROPOSAL",proposal); worker.process("PROPOSAL",proposal,"ja");
        mvc.perform(get("/api/v1/artists/me/proposals").param("lang","ja").header("Authorization",bearer(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].translation.fields.message").value("ja 키링으로 만들어 주세요"))
                .andExpect(jsonPath("$.data.content[0].translation.fields.referenceText").value("ja 호랑이 그림"));
        mvc.perform(get("/api/v1/artists/me/proposals/{id}",proposal).param("lang","ja").header("Authorization",bearer(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.message").value("키링으로 만들어 주세요"))
                .andExpect(jsonPath("$.data.translation.fields.message").value("ja 키링으로 만들어 주세요"));
        mvc.perform(get("/api/v1/members/me/proposals").param("lang","ja").header("Authorization",bearer(fan))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].translation.fields.message").value("ja 키링으로 만들어 주세요"));
    }
    @Test void inquiryScreensAndArtistStudioCarryTranslations() throws Exception {
        long project=saveProject("RECRUITING",0),artist=artistFor(project); Member fan=saveMember(MemberType.FAN),owner=artistMemberOf(artist);
        jdbc.update("insert into project_inquiries(project_id,member_id,content,is_secret,status,answer_content,answered_at,created_at) "
                +"values (?,?,'배송 질문',true,'ANSWERED','다음 달입니다',?,?)",project,fan.getId(),CREATED_AT,CREATED_AT);
        long inquiry=jdbc.queryForObject("select max(id) from project_inquiries where project_id=?",Long.class,project);
        queue.enqueue("INQUIRY",inquiry); queue.enqueue("PROJECT",project);
        worker.process("INQUIRY",inquiry,"en"); worker.process("PROJECT",project,"en");
        mvc.perform(get(PROJECTS+"/inquiries/{id}",inquiry).param("lang","en").header("Authorization",bearer(fan))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.translation.fields.content").value("en 배송 질문"))
                .andExpect(jsonPath("$.data.translation.fields.answerContent").value("en 다음 달입니다"))
                .andExpect(jsonPath("$.data.project.translation.fields.title").value("en 테스트 키링"));
        mvc.perform(get(PROJECTS+"/inquiries/me").param("status","ALL").param("lang","en").header("Authorization",bearer(fan))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].project.translation.fields.title").value("en 테스트 키링"));
        // 작가 상세는 문의 본문과 공동제작 제목이 한 블록에 실린다. 제목 키는 목록과 같다.
        mvc.perform(get("/api/v1/artists/me/inquiries/{id}",inquiry).param("lang","en").header("Authorization",bearer(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("테스트 키링"))
                .andExpect(jsonPath("$.data.translation.status").value("DONE"))
                .andExpect(jsonPath("$.data.translation.fields.content").value("en 배송 질문"))
                .andExpect(jsonPath("$.data.translation.fields.answerContent").value("en 다음 달입니다"))
                .andExpect(jsonPath("$.data.translation.fields.title").value("en 테스트 키링"));
        mvc.perform(get("/api/v1/artists/me/inquiries/{id}",inquiry).param("lang","ko").header("Authorization",bearer(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.translation.status").value("NOT_NEEDED"))
                .andExpect(jsonPath("$.data.translation.fields").isEmpty());
        worker.process("PROJECT",project,"ja");
        mvc.perform(get("/api/v1/artists/me/inquiries/{id}",inquiry).param("lang","ja").header("Authorization",bearer(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.translation.status").value("DONE"))
                .andExpect(jsonPath("$.data.translation.fields.title").value("ja 테스트 키링"))
                .andExpect(jsonPath("$.data.translation.fields.content").doesNotExist());
        mvc.perform(get("/api/v1/artists/me/inquiries").param("status","ALL").param("lang","en").header("Authorization",bearer(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].translation.fields.title").value("en 테스트 키링"))
                .andExpect(jsonPath("$.data.content[0].translation.fields.content").value("en 배송 질문"));
        mvc.perform(get("/api/v1/artists/me/studio-items").param("lang","en").header("Authorization",bearer(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].translation.fields.title").value("en 테스트 키링"));
    }
    @Test void inquiryPreviewUsesFullSourceHashAndOnlyTruncatesTheResponse() throws Exception {
        long project=saveProject("RECRUITING",0);
        Member fan=saveMember(MemberType.FAN),owner=artistMemberOf(artistFor(project));
        String source="\u3000배송\u00a0\u3000질문\n"+"😀가".repeat(100);
        jdbc.update("insert into project_inquiries(project_id,member_id,content,is_secret,status,created_at) values (?,?,?,true,'WAITING',?)",
                project,fan.getId(),source,CREATED_AT);
        long inquiry=jdbc.queryForObject("select max(id) from project_inquiries where project_id=?",Long.class,project);
        queue.enqueue("INQUIRY",inquiry);worker.process("INQUIRY",inquiry,"en");
        String hash=jdbc.queryForObject("select source_hash from content_translations where target_type='INQUIRY' and target_id=? and field_name='content' and language_code='en'",String.class,inquiry);
        String raw="배송 질문 "+"😀가".repeat(100),translated="en "+raw;
        String rawPreview=raw.substring(0,raw.offsetByCodePoints(0,160));
        String translatedPreview=translated.substring(0,translated.offsetByCodePoints(0,160));
        for(int n=0;n<2;n++)mvc.perform(get("/api/v1/artists/me/inquiries").param("lang","en").header("Authorization",bearer(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].preview").value(rawPreview))
                .andExpect(jsonPath("$.data.content[0].translation.fields.content").value(translatedPreview));
        mvc.perform(get("/api/v1/artists/me/inquiries/{id}",inquiry).param("lang","en").header("Authorization",bearer(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content").value(source))
                .andExpect(jsonPath("$.data.translation.fields.content").value("en "+source));
        assertThat(hash).isEqualTo(TranslationSource.hash(source));
        assertThat(jdbc.queryForObject("select source_hash from content_translations where target_type='INQUIRY' and target_id=? and field_name='content' and language_code='en'",String.class,inquiry)).isEqualTo(hash);
        config.setEnabled(false);
        mvc.perform(get("/api/v1/artists/me/inquiries").param("lang","en").header("Authorization",bearer(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].preview").value(rawPreview))
                .andExpect(jsonPath("$.data.content[0].translation.fields.content").doesNotExist());
        mvc.perform(get("/api/v1/artists/me/inquiries").header("Authorization",bearer(saveMember(MemberType.FAN))))
                .andExpect(status().isForbidden());
    }
    @Test void serverWrittenShippingMonthFollowsViewerLanguage() throws Exception {
        long id=saveProject("PRODUCTION",0);
        jdbc.update("update projects set expected_shipping_date='2026-12-20',title=? where id=?","shipping-month-"+id,id);
        for(var expected:Map.of("ko","12월 발송 예정","en","Ships in December","fil","Ships in December","ja","12月発送予定").entrySet())
            mvc.perform(get(PROJECTS).param("lang",expected.getKey()).param("keyword","shipping-month-"+id)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.content[?(@.projectId=="+id+")].expectedShippingText").value(expected.getValue()));
    }
}
