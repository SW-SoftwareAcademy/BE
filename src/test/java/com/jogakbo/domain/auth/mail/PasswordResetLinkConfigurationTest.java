package com.jogakbo.domain.auth.mail;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class PasswordResetLinkConfigurationTest {
    @ParameterizedTest
    @ValueSource(strings = {"dev", "prod"})
    void 기본_재설정_메일은_Android_앱_링크_경로와_인코딩된_토큰을_사용한다(String profile) {
        AuthMailSender sender = mock(AuthMailSender.class);
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withBean(AuthMailSender.class, () -> sender)
                .withUserConfiguration(SmtpPasswordResetSender.class)
                .withPropertyValues("spring.profiles.active=" + profile)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    context.getBean(SmtpPasswordResetSender.class).send("fan@example.test", "test&token");
                    verify(sender).sendPasswordReset("fan@example.test",
                            "https://api.timeto.asia/auth/password/reset?token=test%26token");
                });
    }
}
