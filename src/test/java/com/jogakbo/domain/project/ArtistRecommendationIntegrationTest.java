package com.jogakbo.domain.project;

import com.jogakbo.domain.artist.dto.request.ArtistSearchRequest;
import com.jogakbo.domain.artist.repository.ArtistDiscoveryRepository;
import com.jogakbo.domain.artist.repository.ArtistRecommendationRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import java.time.*;
import java.util.*;
import static com.jogakbo.domain.artist.service.ArtistRecommendationPolicy.*;
import static com.jogakbo.domain.artist.dto.request.ArtistSearchRequest.Genre.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ArtistRecommendationIntegrationTest extends ProjectLifecycleTestSupport {
    static final LocalDateTime NOW=LocalDateTime.of(2026,11,26,12,0);
    @Autowired ArtistDiscoveryRepository discovery;
    @Autowired ArtistRecommendationRepository recommendations;

    @Test void anonymousActivityBeatsPopularityAndNewArtistBeatsInactive() {
        String term=term();
        long active=artist(term+"A","KPOP",true), popular=artist(term+"B","KPOP",false), fresh=artist(term+"C","KPOP",false);
        jdbc.update("update artists set follower_count=100000 where id=?",popular);
        post(active,false,NOW.minusDays(1));
        jdbc.update("update artists set verified_at=? where id=?",NOW.minusDays(2),fresh);
        assertThat(search(term,null,"RECOMMENDED",0,20).getContent()).containsSubsequence(active,popular);
        // Same base state: new artist bonus always exceeds daily shuffle.
        jdbc.update("update artists set follower_count=0 where id=?",popular);
        assertThat(search(term,null,"RECOMMENDED",0,20).getContent()).containsSubsequence(fresh,popular);
    }

    @Test void countryUsesOnlyMemberCountryAndPublicProjectParticipants() {
        String term=term();long jp=artist(term+"A",null,true),us=artist(term+"B",null,true);
        Member fan=saveMember(MemberType.FAN);
        destination(project(jp),"JP",0);destination(project(us),"US",10);
        assertThat(search(term,fan.getId(),"RECOMMENDED",0,20).getContent()).containsExactly(jp,us);
        jdbc.update("update projects set status='SHIPPED' where artist_id in (?,?)",jp,us);
        jdbc.update("update project_countries set participant_count=10 where project_id=?",project(jp));
        assertThat(search(term,fan.getId(),"RECOMMENDED",0,20).getContent()).containsExactly(jp,us);
        jdbc.update("update projects set status='TAKEN_DOWN' where artist_id=?",jp);
        jdbc.update("update members set country_code=null where id=?",fan.getId());
        assertThat(recommendations.context(fan.getId()).country()).isNull();
    }

    @Test void oneLikePromotesTasteButCannotBeatLargeCommonGapAndMoreHistoryCanLead() {
        String term=term();long liked=artist(term+"A","CHARACTER",false),other=artist(term+"B","KPOP",false),active=artist(term+"C","KPOP",true);
        Member fan=saveMember(MemberType.FAN);
        jdbc.update("update members set country_code=null where id=?",fan.getId());
        post(active,false,NOW.minusDays(1));
        like(fan,"PROJECT",project(liked));
        assertThat(search(term,fan.getId(),"RECOMMENDED",0,20).getContent()).containsExactly(active,liked,other);
        // Without recent-post/soon bonuses, concentrated preference can overcome active-only common score.
        jdbc.update("update posts set hidden=true where artist_id=?",active);
        jdbc.update("update projects set funding_end_at=? where artist_id=?",NOW.plusDays(8),active);
        for(int i=0;i<5;i++)like(fan,"POST",post(liked,false,NOW.minusDays(40)));
        assertThat(search(term,fan.getId(),"RECOMMENDED",0,20).getContent()).containsExactly(liked,active,other);
    }

    @Test void historyCombinesActionsCapsPerArtistAndExcludesCancelledExpiredAndReviews() {
        Member fan=saveMember(MemberType.FAN);String term=term();
        long owner=artist(term+"A","CHARACTER,WEBTOON",false),excluded=artist(term+"B","KPOP",false);
        ticketWithPayment(project(excluded),fan,"JP",1,"CANCELLED","WAITING");
        ticketWithPayment(project(excluded),fan,"JP",2,"EXPIRED","WAITING");
        like(fan,"REVIEW",project(excluded));
        assertThat(recommendations.context(fan.getId()).taste()).isEmpty();
        ticketWithPayment(project(owner),fan,"JP",1,"BOARDING","WAITING");
        follow(fan,owner);like(fan,"PROJECT",project(owner));like(fan,"POST",post(owner,false,NOW));
        assertThat(recommendations.context(fan.getId()).taste()).isEqualTo(taste(List.of(new History(owner,"CHARACTER,WEBTOON",5))));
    }

    @Test void surveyResponsesAndPostLikesResolveToTheirOwnArtistAndNonFansHaveNoTaste() {
        Member fan=saveMember(MemberType.FAN);long owner=artist(term(),"CHARACTER",false);
        long post=post(owner,false,NOW);like(fan,"POST",post);
        jdbc.update("""
                insert into surveys(artist_id,title,goods_type,status,survey_type,version,cancellation_notified_count,goal_amount,price_tiers,deadline,created_at,updated_at)
                values(?,'survey','KEYRING','OPEN','NORMAL',0,0,300000,%s,?,?,?)
                """.formatted(jsonParameter()),owner,"[]",NOW.plusDays(1),NOW,NOW);
        long survey=jdbc.queryForObject("select max(id) from surveys where artist_id=?",Long.class,owner);
        jdbc.update("insert into survey_responses(survey_id,member_id,country_code,quantity,responded_at) values(?,?,'JP',1,?)",survey,fan.getId(),NOW);
        assertThat(recommendations.context(fan.getId()).taste()).isEqualTo(taste(List.of(new History(owner,"CHARACTER",2))));
        assertThat(recommendations.context(saveMember(MemberType.ARTIST).getId()).taste()).isEmpty();
    }

    @Test void followsArePenalizedWithoutChangingTotalAndPagesAreStable() throws Exception {
        String term=term();Member fan=saveMember(MemberType.FAN);
        List<Long> ids=new ArrayList<>();for(int i=0;i<8;i++)ids.add(artist(term+i,null,false));
        follow(fan,ids.getFirst());
        var all=search(term,fan.getId(),"RECOMMENDED",0,20);
        assertThat(all.getTotalElements()).isEqualTo(8);
        assertThat(all.getContent().getLast()).isEqualTo(ids.getFirst());
        List<Long> paged=new ArrayList<>();for(int i=0;i<4;i++)paged.addAll(search(term,fan.getId(),"RECOMMENDED",i,2).getContent());
        assertThat(paged).containsExactlyElementsOf(all.getContent()).doesNotHaveDuplicates();
        assertThat(search(term,fan.getId(),"RECOMMENDED",0,20).getContent()).isEqualTo(all.getContent());
        mvc.perform(get("/api/v1/artists").param("keyword",term).param("memberId",fan.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].following").value(false));
        mvc.perform(get("/api/v1/artists").param("keyword",term).header("Authorization",bearer(fan)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[7].artistId").value(ids.getFirst()))
                .andExpect(jsonPath("$.data.content[7].following").value(true));
    }

    @Test void combinedFiltersPreserveTotalsAndOtherSortsAndPublicVisibility() {
        String term=term();long a=artist(term+"A","CHARACTER",true),b=artist(term+"B","CHARACTER",true),hidden=artist(term+"C","CHARACTER",true);
        jdbc.update("update members set status='SUSPENDED' where id=(select member_id from artists where id=?)",hidden);
        jdbc.update("update artists set follower_count=20,created_at=? where id=?",NOW.minusDays(50),a);
        jdbc.update("update artists set follower_count=10,created_at=? where id=?",NOW.minusDays(40),b);
        for(String sort:List.of("RECOMMENDED","NEWEST","FOLLOWERS","ACTIVE_PROJECTS")) {
            var request=ArtistSearchRequest.parse(term,"CHARACTER","HAS_ACTIVE_PROJECT","KEYRING",sort,"0","20");
            var result=discovery.search(request,NOW,PageRequest.of(0,20),recommendations.context(null),123);
            assertThat(result.getTotalElements()).isEqualTo(2);
            if(sort.equals("NEWEST")||sort.equals("ACTIVE_PROJECTS"))assertThat(result.getContent()).containsExactly(b,a);
            if(sort.equals("FOLLOWERS"))assertThat(result.getContent()).containsExactly(a,b);
        }
    }

    @Test void hiddenPostsAndTakenDownProjectsDoNotIncreaseScoreAndPopularityDenominatorIsGlobal() {
        String term=term();long a=artist(term+"A",null,false),b=artist(term+"B",null,false);
        post(a,true,NOW.minusDays(1));
        jdbc.update("update projects set status='TAKEN_DOWN' where artist_id=?",a);
        var before=search(term,null,"RECOMMENDED",0,20).getContent();
        jdbc.update("delete from posts where artist_id=?",a);
        assertThat(search(term,null,"RECOMMENDED",0,20).getContent()).isEqualTo(before);
        // A huge public follower count outside the filter must still normalize a's popularity.
        long outside=artist(term(),null,false);
        jdbc.update("update artists set follower_count=1000000 where id=?",outside);
        jdbc.update("update artists set follower_count=5 where id=?",a);
        jdbc.update("update artists set verified_at=? where id=?",NOW.minusDays(1),b);
        assertThat(search(term,null,"RECOMMENDED",0,20).getContent()).containsExactly(b,a);
    }

    @Test void sqlAndJavaShuffleMatchAcrossBothDatabases() {
        long seed=dailySeed(17L,NOW.toLocalDate());
        for(long id:List.of(1L,2L,12345L,Long.MAX_VALUE)) {
            double actual=jdbc.queryForObject("select cast(? as double) * mod(mod(cast(? as decimal(19,0)),cast(? as decimal(19,0)))*?+?,cast(? as decimal(19,0))) / (? - 1)",Double.class,
                    DAILY,id,SHUFFLE_MODULUS,SHUFFLE_MULTIPLIER,seed,SHUFFLE_MODULUS,SHUFFLE_MODULUS);
            assertThat(actual).isCloseTo(dailyScore(id,seed),org.assertj.core.data.Offset.offset(1e-8));
        }
    }

    private String term(){return UUID.randomUUID().toString().substring(0,10);}
    private long artist(String name,String genres,boolean active){
        long project=saveProject(active?"RECRUITING":"SHIPPED",0);
        long id=jdbc.queryForObject("select artist_id from projects where id=?",Long.class,project);
        jdbc.update("update artists set artist_name=?,genres=?,created_at=?,verified_at=null where id=?",name,genres,NOW.minusDays(60),id);
        jdbc.update("update projects set funding_start_at=?,funding_end_at=? where id=?",NOW.minusDays(2),NOW.plusDays(2),project);
        return id;
    }
    private long project(long artist){return jdbc.queryForObject("select max(id) from projects where artist_id=?",Long.class,artist);}
    private long post(long artist,boolean hidden,LocalDateTime created){
        jdbc.update("insert into posts(artist_id,content,like_count,hidden,created_at,updated_at) values(?,'recommendation',0,?,?,?)",artist,hidden,created,created);
        return jdbc.queryForObject("select max(id) from posts where artist_id=?",Long.class,artist);
    }
    private void like(Member fan,String type,long id){jdbc.update("insert into likes(member_id,target_type,target_id,created_at) values(?,?,?,?)",fan.getId(),type,id,NOW);}
    private void follow(Member fan,long artist){jdbc.update("insert into artist_follows(member_id,artist_id,notify_new_project,notify_production_update,created_at) values(?,?,false,false,?)",fan.getId(),artist,NOW);}
    private Page<Long> search(String term,Long member,String sort,int page,int size){
        return discovery.search(ArtistSearchRequest.parse(term,null,null,null,sort,""+page,""+size),NOW,PageRequest.of(page,size),
                recommendations.context(member),dailySeed(member,NOW.toLocalDate()));
    }
}
