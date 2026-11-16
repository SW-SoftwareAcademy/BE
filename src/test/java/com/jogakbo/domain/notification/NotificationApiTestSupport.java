package com.jogakbo.domain.notification;

import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

@SpringBootTest(properties = {
        "spring.datasource.url=${NOTIFICATION_TEST_DB_URL:jdbc:h2:mem:notification;MODE=MySQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.driver-class-name=${NOTIFICATION_TEST_DB_DRIVER:org.h2.Driver}",
        "spring.datasource.username=${NOTIFICATION_TEST_DB_USERNAME:sa}",
        "spring.datasource.password=${NOTIFICATION_TEST_DB_PASSWORD:}",
        "spring.jpa.hibernate.ddl-auto=${NOTIFICATION_TEST_DDL_AUTO:create-drop}",
        "logging.level.org.hibernate.SQL=OFF"
})
@ActiveProfiles({"dev", "test"})
@AutoConfigureMockMvc
abstract class NotificationApiTestSupport {
    @Autowired MockMvc mvc;
    @Autowired MemberRepository members;
    @Autowired SessionService sessions;
    @Autowired JdbcTemplate jdbc;

    Member saveFan() {
        String name = UUID.randomUUID().toString().substring(0, 18);
        Member fan = Member.createLocal(name + "@example.test", "unused-password-hash", name, "KR", "ko");
        fan.configureSignup(MemberType.FAN, null);
        return members.saveAndFlush(fan);
    }

    String bearer(Member fan) {
        return "Bearer " + sessions.create(fan).accessToken();
    }
}
