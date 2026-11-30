package com.fincore.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.regex.Pattern;

@Service
public class JwtService {
    private static final int MIN_SECRET_BYTES = 32;
    private static final Pattern PLACEHOLDER_SECRET =
            Pattern.compile("(?i)(change[\\s_-]*me|replace|placeholder|your[\\s_-]*secret|example|sample|todo|fixme)");

    private final SecretKey key;
    private final long expirationSeconds;

    public JwtService(@Value("${fincore.security.jwt-secret:}") String secret,
                      @Value("${fincore.security.jwt-expiration-minutes:120}") long expirationMinutes) {
        String value = secret == null ? "" : secret.trim();
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES || PLACEHOLDER_SECRET.matcher(value).find()) {
            throw new IllegalStateException(
                    "fincore.security.jwt-secret must be a non-placeholder value of at least 32 bytes");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.expirationSeconds = expirationMinutes * 60;
    }

    public String generateToken(UserDetails userDetails) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(userDetails.getUsername())
                .claim("authorities", userDetails.getAuthorities().stream().map(a -> a.getAuthority()).toList())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(expirationSeconds)))
                .signWith(key)
                .compact();
    }

    public Claims parse(String token) {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }

    public long expirationSeconds() {
        return expirationSeconds;
    }
}
