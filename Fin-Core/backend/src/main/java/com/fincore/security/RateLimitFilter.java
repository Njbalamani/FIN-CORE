package com.fincore.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

@Component
public class RateLimitFilter extends OncePerRequestFilter {
    private static final int MAX_BUCKETS = 10_000;
    private static final long IDLE_NANOS = TimeUnit.MINUTES.toNanos(10);
    private final int capacity;
    private final int refillPerMinute;
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final AtomicLong requests = new AtomicLong();

    public RateLimitFilter(@Value("${fincore.security.rate-limit.capacity:120}") int capacity,
                           @Value("${fincore.security.rate-limit.refill-per-minute:120}") int refillPerMinute) {
        this.capacity = capacity;
        this.refillPerMinute = refillPerMinute;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (request.getRequestURI().startsWith("/actuator/") || request.getRequestURI().startsWith("/swagger-ui")
                || "OPTIONS".equalsIgnoreCase(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String principal = auth != null && auth.isAuthenticated() ? auth.getName() : request.getRemoteAddr();
        String key = principal + "|" + routeKey(request.getRequestURI());
        Bucket bucket = buckets.computeIfAbsent(key, k -> new Bucket(capacity, refillPerMinute));
        if (!bucket.tryConsume()) {
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setHeader("Retry-After", "1");
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"error\":\"RATE_LIMITED\",\"message\":\"Too many requests\",\"timestamp\":\""
                    + Instant.now() + "\"}");
            return;
        }
        if ((requests.incrementAndGet() & 255) == 0 || buckets.size() > MAX_BUCKETS) {
            evictIdleBuckets();
        }
        chain.doFilter(request, response);
    }

    private void evictIdleBuckets() {
        long now = System.nanoTime();
        buckets.entrySet().removeIf(entry -> entry.getValue().isIdle(now));
    }

    static String routeKey(String uri) {
        if (uri == null || uri.isBlank()) {
            return "/";
        }
        String[] parts = uri.split("/");
        StringBuilder key = new StringBuilder();
        int included = 0;
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            key.append('/').append(part);
            if (++included == 2) {
                break;
            }
        }
        return key.length() == 0 ? "/" : key.toString();
    }

    private static final class Bucket {
        private final int capacity;
        private final double refillPerSecond;
        private double tokens;
        private long lastRefillNanos;
        private long lastSeenNanos;

        private Bucket(int capacity, int refillPerMinute) {
            this.capacity = capacity;
            this.refillPerSecond = refillPerMinute / 60.0;
            this.tokens = capacity;
            this.lastRefillNanos = System.nanoTime();
            this.lastSeenNanos = lastRefillNanos;
        }

        synchronized boolean tryConsume() {
            long now = System.nanoTime();
            lastSeenNanos = now;
            double elapsed = (now - lastRefillNanos) / 1_000_000_000.0;
            tokens = Math.min(capacity, tokens + elapsed * refillPerSecond);
            lastRefillNanos = now;
            if (tokens < 1) {
                return false;
            }
            tokens -= 1;
            return true;
        }

        synchronized boolean isIdle(long now) {
            return now - lastSeenNanos > IDLE_NANOS;
        }
    }
}
