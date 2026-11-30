package com.fincore.service;

import org.springframework.stereotype.Component;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

@Component
public class ReferenceGenerator {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    public String next(String prefix) {
        return prefix + "-" + DATE.format(Instant.now()) + "-" +
                UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    public String customerNumber() {
        return "CUS" + UUID.randomUUID().toString().replace("-", "").substring(0, 9).toUpperCase();
    }

    public String accountNumber() {
        return "FC" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
    }
}
