package com.jogakbo.domain.auth.mail;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.io.UncheckedIOException;

import static java.nio.charset.StandardCharsets.UTF_8;

@Component
public class AuthMailSender {

    private static final String UNREQUESTED = "직접 요청하지 않았다면 이 메일을 무시해 주세요.";
    private static final ClassPathResource LOGO = new ClassPathResource("mail/jogakbo-logo.png");

    private final JavaMailSender mailSender;
    private final String from;
    private final String layout;
    private final String verificationTemplate;
    private final String passwordResetTemplate;

    AuthMailSender(JavaMailSender mailSender, @Value("${app.mail.from:no-reply@jogakbo.com}") String from) {
        this.mailSender = mailSender;
        this.from = from;
        this.layout = readTemplate("auth-layout.html");
        this.verificationTemplate = readTemplate("verification-code.html");
        this.passwordResetTemplate = readTemplate("password-reset.html");
    }

    void sendVerificationCode(String email, String code) {
        String title = "이메일을 인증해 주세요";
        String description = "조각보 회원가입 화면에 아래 인증번호를 입력해 주세요.";
        String plainText = description + "\n\n인증번호: " + code + "\n발급 후 3분 동안 유효해요.\n\n" + UNREQUESTED;
        String content = verificationTemplate.replace("{{code}}", HtmlUtils.htmlEscape(code));
        send(email, "[JOGAKBO] 이메일 인증번호", title, description, content, plainText);
    }

    void sendPasswordReset(String email, String url) {
        String title = "새 비밀번호를 설정해 주세요";
        String description = "조각보에서 비밀번호 재설정을 요청했어요.";
        String plainText = description + "\n\n" + url + "\n\n이 링크는 30분 동안 한 번 사용할 수 있어요.\n\n" + UNREQUESTED;
        String content = passwordResetTemplate.replace("{{resetUrl}}", HtmlUtils.htmlEscape(url));
        send(email, "[JOGAKBO] 비밀번호 재설정", title, description, content, plainText);
    }

    private void send(String email, String subject, String title, String description, String content, String plainText) {
        String html = layout.replace("{{title}}", HtmlUtils.htmlEscape(title))
                .replace("{{description}}", HtmlUtils.htmlEscape(description))
                .replace("{{unrequested}}", UNREQUESTED)
                .replace("{{content}}", content);

        mailSender.send(message -> {
            MimeMessageHelper helper = new MimeMessageHelper(message, MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED, UTF_8.name());
            helper.setFrom(from, "조각보");
            helper.setTo(email);
            helper.setSubject(subject);
            helper.setText(plainText, html);
            helper.addInline("jogakbo-logo", LOGO, "image/png");
        });
    }

    private static String readTemplate(String name) {
        try {
            return new ClassPathResource("mail/" + name).getContentAsString(UTF_8);
        } catch (IOException exception) {
            throw new UncheckedIOException("메일 템플릿을 읽을 수 없습니다. " + name, exception);
        }
    }
}
