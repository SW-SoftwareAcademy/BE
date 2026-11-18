package com.jogakbo.domain.notification.service;

import java.util.Map;

public interface PushSender {
    Result send(String registrationToken, Message message);

    enum Result {
        SENT, UNREGISTERED, FAILED
    }

    record Message(String title, String body, Map<String, String> data) {
    }
}
