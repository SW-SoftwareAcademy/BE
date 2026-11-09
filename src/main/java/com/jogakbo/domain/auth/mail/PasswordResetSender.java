package com.jogakbo.domain.auth.mail;

public interface PasswordResetSender {
    void send(String email, String token);
}

