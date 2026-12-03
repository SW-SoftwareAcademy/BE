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
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.nullValue;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:member_address;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.auth.password-reset-link-base-url=https://test.example.com/reset",
        "app.jwt.secret=test-jwt-secret-key-with-at-least-32-characters"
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

    @Test
    void savesTheFirstAddressAsDefaultAndMovesTheDefaultOnlyWhenRequested() throws Exception {
        String authorization = bearer(saveFan("newaddress"));

        mvc.perform(post(ADDRESSES).header("Authorization", authorization).contentType(MediaType.APPLICATION_JSON)
                        .content(addressBody("집", "kr", false)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.countryCode").value("KR"))
                .andExpect(jsonPath("$.data.isDefault").value(true));
        mvc.perform(post(ADDRESSES).header("Authorization", authorization).contentType(MediaType.APPLICATION_JSON)
                        .content(addressBody("회사", "JP", false)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.isDefault").value(false));
        mvc.perform(post(ADDRESSES).header("Authorization", authorization).contentType(MediaType.APPLICATION_JSON)
                        .content(addressBody("가족", "US", true)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.isDefault").value(true));
        mvc.perform(get(ADDRESSES).header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.addresses[0].name").value("가족"))
                .andExpect(jsonPath("$.data.addresses[1].name").value("집"))
                .andExpect(jsonPath("$.data.addresses[1].isDefault").value(false));
    }

    @Test
    void rejectsAnUnsupportedShippingCountry() throws Exception {
        String authorization = bearer(saveFan("badcountry"));
        mvc.perform(post(ADDRESSES).header("Authorization", authorization).contentType(MediaType.APPLICATION_JSON)
                        .content(addressBody("집", "CN", false)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GLOBAL400"));
        mvc.perform(get(ADDRESSES).header("Authorization", authorization))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.addresses").isEmpty());
    }

    @Test
    void editsProvidedFieldsAndPromotesAnOwnedAddress() throws Exception {
        Member fan = saveFan("editaddr");
        MemberAddress original = saveAddress(fan, "집", "서울시", true);
        MemberAddress target = addresses.saveAndFlush(MemberAddress.create(fan.getId(), "회사", "one", "+82 10-1234-5678",
                "KR", "서울시 종로구", "3층", false));
        String authorization = bearer(fan);

        mvc.perform(patch(ADDRESSES + "/" + target.getId()).header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"새 회사","addressDetail":null,"isDefault":true}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("새 회사"))
                .andExpect(jsonPath("$.data.recipientName").value("one"))
                .andExpect(jsonPath("$.data.addressDetail").value(nullValue()))
                .andExpect(jsonPath("$.data.isDefault").value(true));
        mvc.perform(get(ADDRESSES).header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.addresses[0].addressId").value(target.getId()))
                .andExpect(jsonPath("$.data.addresses[1].addressId").value(original.getId()))
                .andExpect(jsonPath("$.data.addresses[1].isDefault").value(false));
    }

    @Test
    void refusesAnotherMembersAddressAndAllowsClearingTheDefault() throws Exception {
        Member owner = saveFan("addruser");
        MemberAddress primary = saveAddress(owner, "집", "서울시", true);
        String authorization = bearer(owner);
        String stranger = bearer(saveFan("stranger"));

        mvc.perform(patch(ADDRESSES + "/" + primary.getId()).header("Authorization", stranger)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"name":"변경"}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MEMBER404_01"));
        mvc.perform(patch(ADDRESSES + "/" + primary.getId()).header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"isDefault":false}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.isDefault").value(false));
        mvc.perform(get("/api/v1/members/me").header("Authorization", authorization))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.defaultAddress").isEmpty());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(ADDRESSES + "/" + primary.getId())
                .header("Authorization", stranger)).andExpect(status().isNotFound());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(ADDRESSES + "/" + primary.getId())
                .header("Authorization", authorization)).andExpect(status().isNoContent());
        mvc.perform(get(ADDRESSES).header("Authorization", authorization)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.addresses").isEmpty());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(ADDRESSES + "/" + primary.getId())
                .header("Authorization", authorization)).andExpect(status().isNotFound());
        mvc.perform(patch(ADDRESSES + "/abc").header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GLOBAL400"));
    }

    @Test
    void rejectsFullWidthSpacesInRequiredAddressFields() throws Exception {
        Member fan = saveFan("blankaddr");
        MemberAddress target = saveAddress(fan, "집", "서울시", true);
        String authorization = bearer(fan);
        String path = ADDRESSES + "/" + target.getId();

        for (String field : new String[]{"name", "recipientName", "phoneNumber", "address"}) {
            mvc.perform(patch(path).header("Authorization", authorization).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"%s\":\"\u3000\"}".formatted(field)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        }
        mvc.perform(patch(path).header("Authorization", authorization).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\u3000회사\u3000\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("회사"))
                .andExpect(jsonPath("$.data.recipientName").value("받는 분"));
    }

    private String addressBody(String name, String country, boolean primary) {
        return """
                {
                  "name":"%s","recipientName":"one","phoneNumber":"+82 10-1234-5678",
                  "countryCode":"%s","address":"테스트 주소","isDefault":%s
                }
                """.formatted(name, country, primary);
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
