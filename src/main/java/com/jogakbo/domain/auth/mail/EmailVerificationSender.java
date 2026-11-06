package com.jogakbo.domain.auth.mail;

public interface EmailVerificationSender {

    void send(String email, String code);
}
