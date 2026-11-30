package com.fincore.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class SandboxEmailGateway {
    private static final Logger log = LoggerFactory.getLogger(SandboxEmailGateway.class);

    public void send(String to, String subject, String body) {
        log.info("[SANDBOX EMAIL] to={} subject={} body={}", to, subject, body);
    }

    public void logDeliveryFailure(String channel, String reason) {
        log.warn("[SANDBOX] {} delivery failed: {}", channel, reason);
    }
}
