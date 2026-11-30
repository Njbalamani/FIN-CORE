package com.fincore.security;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RateLimitFilterTest {

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void pathVariablesShareABucket() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(1, 0);
        AtomicInteger chainCalls = new AtomicInteger();
        FilterChain chain = (request, response) -> chainCalls.incrementAndGet();

        MockHttpServletResponse first = new MockHttpServletResponse();
        filter.doFilter(request("GET", "/api/transactions/TX-1", "127.0.0.1"), first, chain);

        MockHttpServletResponse second = new MockHttpServletResponse();
        filter.doFilter(request("GET", "/api/transactions/TX-2", "127.0.0.1"), second, chain);

        assertEquals(200, first.getStatus());
        assertEquals(429, second.getStatus());
        assertEquals("1", second.getHeader("Retry-After"));
        assertEquals(1, chainCalls.get());
    }

    @Test
    void authenticatedPrincipalsHaveSeparateBuckets() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(1, 0);
        AtomicInteger chainCalls = new AtomicInteger();
        FilterChain chain = (request, response) -> chainCalls.incrementAndGet();

        authenticate("alice");
        MockHttpServletResponse alice = new MockHttpServletResponse();
        filter.doFilter(request("GET", "/api/transactions/recent", "127.0.0.1"), alice, chain);

        authenticate("bob");
        MockHttpServletResponse bob = new MockHttpServletResponse();
        filter.doFilter(request("GET", "/api/transactions/recent", "127.0.0.1"), bob, chain);

        assertEquals(200, alice.getStatus());
        assertEquals(200, bob.getStatus());
        assertEquals(2, chainCalls.get());
    }

    @Test
    void preflightRequestsBypassTheLimiter() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(0, 0);
        AtomicInteger chainCalls = new AtomicInteger();
        FilterChain chain = (request, response) -> chainCalls.incrementAndGet();

        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request("OPTIONS", "/api/transactions/recent", "127.0.0.1"), response, chain);

        assertEquals(200, response.getStatus());
        assertEquals(1, chainCalls.get());
    }

    @Test
    void routeKeysCollapseResourceIdentifiers() {
        assertEquals("/api/transactions", RateLimitFilter.routeKey("/api/transactions/TX-1/statement"));
        assertEquals("/api/admin", RateLimitFilter.routeKey("/api/admin/users/123/unlock"));
        assertEquals("/", RateLimitFilter.routeKey(""));
    }

    private static MockHttpServletRequest request(String method, String uri, String remoteAddress) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setRemoteAddr(remoteAddress);
        return request;
    }

    private static void authenticate(String username) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(username, null, List.of()));
    }
}
