package com.jogakbo.global.config;

import com.jogakbo.domain.auth.mail.AuthMailSender;
import com.jogakbo.domain.auth.mail.SmtpPasswordResetSender;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.mail.MailSenderAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import static org.assertj.core.api.Assertions.assertThat;

class MailConfigurationTest {
    @Test
    void developmentCanCreatePasswordResetSenderWithoutLinkEnvironmentVariable() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withConfiguration(AutoConfigurations.of(MailSenderAutoConfiguration.class))
                .withUserConfiguration(AuthMailSender.class, SmtpPasswordResetSender.class)
                .withPropertyValues("spring.profiles.active=dev")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(SmtpPasswordResetSender.class);
                    assertThat(context.getEnvironment().getProperty("app.auth.password-reset-link-base-url"))
                            .isEqualTo("https://api.timeto.asia/auth/password/reset");
                });
    }

    @Test
    void productionRequiresStarttlsEvenWhenLegacyFlagsAreFalseAndHasFiniteTimeouts() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withConfiguration(AutoConfigurations.of(MailSenderAutoConfiguration.class))
                .withPropertyValues("spring.profiles.active=prod", "MAIL_STARTTLS_ENABLE=false", "MAIL_STARTTLS_REQUIRED=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var properties = context.getBean(JavaMailSenderImpl.class).getJavaMailProperties();
                    assertThat(properties.getProperty("mail.smtp.starttls.enable")).isEqualTo("true");
                    assertThat(properties.getProperty("mail.smtp.starttls.required")).isEqualTo("true");
                    for (String name : java.util.List.of("connectiontimeout", "timeout", "writetimeout")) {
                        assertThat(Integer.parseInt(properties.getProperty("mail.smtp." + name))).isPositive();
                    }
                });
    }
}
