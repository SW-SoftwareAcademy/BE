package com.jogakbo.domain.member;

import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberAddress;
import com.jogakbo.domain.member.repository.MemberAddressRepository;
import com.jogakbo.domain.member.repository.MemberRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:member_address;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.auth.password-reset-link-base-url=https://test.example.com/reset",
        "app.jwt.secret=test-jwt-secret-key-with-at-least-32-characters",
        "app.rejoin.hmac-secret=test-rejoin-secret-with-at-least-32-characters"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
class MemberAddressIntegrationTest {
    private static final String ADDRESSES = "/api/v1/members/me/addresses";

    @Autowired MockMvc mvc;
    @Autowired MemberRepository members;
    @Autowired SessionService sessions;
    @Autowired MemberAddressRepository addresses;

    @Test
    void listsOnlyOwnAddressesWithDefaultFirstAndTheRestInRegistrationOrder() throws Exception {
        Member fan = saveFan("listfan");
        Member other = saveFan("listother");
        MemberAddress first = saveAddress(fan, "첫 배송지", "서울시", false);
        MemberAddress primary = saveAddress(fan, "기본 배송지", "서울시\n종로구", true);
        MemberAddress last = saveAddress(fan, "마지막 배송지", "부산시", false);
        saveAddress(other, "타인 배송지", "대전시", true);
        String authorization = bearer(fan);

        mvc.perform(get(ADDRESSES).header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.addresses.length()").value(3))
                .andExpect(jsonPath("$.data.addresses[0].addressId").value(primary.getId()))
                .andExpect(jsonPath("$.data.addresses[0].isDefault").value(true))
                .andExpect(jsonPath("$.data.addresses[1].addressId").value(first.getId()))
                .andExpect(jsonPath("$.data.addresses[2].addressId").value(last.getId()));
        mvc.perform(get("/api/v1/members/me").header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.defaultAddress.addressId").value(primary.getId()))
                .andExpect(jsonPath("$.data.defaultAddress.summary").value("서울시 종로구"));
    }

    @Test
    void returnsAnEmptyListForAFanWithoutAddressesAndRequiresAuthentication() throws Exception {
        Member fan = saveFan("emptyfan");
        mvc.perform(get(ADDRESSES).header("Authorization", bearer(fan)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.addresses").isEmpty());
        mvc.perform(get(ADDRESSES))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH401"));
    }

    private Member saveFan(String nickname) {
        return members.saveAndFlush(Member.createLocal(nickname + "@example.com", "unused", nickname, "KR", "ko"));
    }

    private MemberAddress saveAddress(Member member, String name, String address, boolean primary) {
        return addresses.saveAndFlush(MemberAddress.create(member.getId(), name, "받는 분", "+82 10-1234-5678",
                "KR", address, null, primary));
    }

    private String bearer(Member member) {
        return "Bearer " + sessions.create(member).accessToken();
    }
}
