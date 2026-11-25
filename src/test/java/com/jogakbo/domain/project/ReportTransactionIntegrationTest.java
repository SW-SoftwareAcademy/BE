package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.notification.service.NotificationPublisher;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

// The spy creates a separate context; its create-drop schema must be isolated too.
@TestPropertySource(properties = {
        "spring.datasource.url=${PROJECT_FEATURE_TEST_DB_URL:jdbc:h2:mem:report_transactions;MODE=MySQL;DB_CLOSE_DELAY=-1}"
})
class ReportTransactionIntegrationTest extends ReportTestSupport {
    @MockitoSpyBean NotificationPublisher notifications;

    @Test
    void noticePersistenceFailureRollsBackThirdWarningAndCascadeAndRetryExecutesOnce() throws Exception {
        long project = saveProject("PAYMENT", 0), artist = artistId(project);
        jdbc.update("update artists set warning_count=2 where id=?", artist);
        var fan = saveMember(MemberType.FAN);
        long report = submit(project, bearer(fan)), version = revision(project);
        String admin = admin();
        doThrow(new IllegalStateException("isolated notification write failure")).when(notifications).publish(eq(fan.getId()), any(), any());
        resolve(admin, "PROJECT", project, List.of(report), "WARN_ARTIST", "세 번째 경고", version, null, 500);
        assertThat(jdbc.queryForObject("select warning_count from artists where id=?", Integer.class, artist)).isEqualTo(2);
        assertThat(sqlString("select status from reports where id=?", report)).isEqualTo("RECEIVED");
        assertThat(sqlString("select status from projects where id=?", project)).isEqualTo("PAYMENT");
        assertThat(jdbc.queryForObject("select count(*) from moderation_refund_work where project_id=?", Long.class, project)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from report_resolutions where artist_id=?", Long.class, artist)).isZero();
        reset(notifications);
        resolve(admin, "PROJECT", project, List.of(report), "WARN_ARTIST", "세 번째 경고", version, null, 200);
        assertThat(jdbc.queryForObject("select warning_count from artists where id=?", Integer.class, artist)).isEqualTo(3);
        assertThat(jdbc.queryForObject("select count(*) from moderation_refund_work where project_id=?", Long.class, project)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from notifications where member_id=?", Long.class, fan.getId())).isEqualTo(1);
    }
}
