package com.fincore;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fincore.domain.AuditLog;
import com.fincore.domain.Role;
import com.fincore.domain.User;
import com.fincore.repository.AuditLogRepository;
import com.fincore.repository.UserRepository;
import com.fincore.security.AuthenticatedUser;
import com.fincore.security.JwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "fincore.security.max-failed-logins=3")
class LoginLockoutIntegrationTest {
    private static final int MAX_FAILED_LOGINS = 3;
    private static final String PASSWORD = "Test@12345";

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired AuditLogRepository auditLogRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JwtService jwtService;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private User target;
    private User admin;
    private String unknownUsername;

    @BeforeEach
    void setUp() {
        target = TestFixture.user(userRepository, passwordEncoder, "lockout-target", Role.CUSTOMER);
        admin = TestFixture.user(userRepository, passwordEncoder, "lockout-admin", Role.BANK_ADMIN);
        unknownUsername = "lockout-missing-" + UUID.randomUUID().toString().substring(0, 8);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        List<AuditLog> logs = auditLogRepository.findAll().stream()
                .filter(log -> "User".equals(log.getEntityType())
                        && (target.getId().toString().equals(log.getEntityId())
                        || (log.getDetails() != null
                        && log.getDetails().contains("username=" + unknownUsername))))
                .toList();
        auditLogRepository.deleteAll(logs);
        userRepository.deleteById(target.getId());
        userRepository.deleteById(admin.getId());
    }

    @Test
    void failuresBelowThresholdDoNotLockAndThresholdFailureLocks() throws Exception {
        for (int attempt = 1; attempt < MAX_FAILED_LOGINS; attempt++) {
            badLogin(target.getUsername());
            User current = reloadTarget();
            assertEquals(attempt, current.getFailedLoginAttempts());
            assertFalse(current.isLocked());
        }

        badLogin(target.getUsername());
        User locked = reloadTarget();
        assertEquals(MAX_FAILED_LOGINS, locked.getFailedLoginAttempts());
        assertTrue(locked.isLocked());
    }

    @Test
    void lockedAndUnknownUsersReturnIdenticalGenericUnauthorizedResponse() throws Exception {
        for (int attempt = 0; attempt < MAX_FAILED_LOGINS; attempt++) {
            badLogin(target.getUsername());
        }

        String lockedResponse = attemptLogin(target.getUsername(), PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("Invalid username or password"))
                .andReturn().getResponse().getContentAsString();

        String unknownResponse = attemptLogin(unknownUsername, PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("Invalid username or password"))
                .andReturn().getResponse().getContentAsString();

        assertEquals(genericBody(lockedResponse), genericBody(unknownResponse));
        assertEquals(MAX_FAILED_LOGINS, reloadTarget().getFailedLoginAttempts());
    }

    @Test
    void adminUnlockResetsFailureStateAndRestoresLogin() throws Exception {
        for (int attempt = 0; attempt < MAX_FAILED_LOGINS; attempt++) {
            badLogin(target.getUsername());
        }

        mockMvc.perform(post("/api/admin/users/{id}/unlock", target.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(target.getId().toString()))
                .andExpect(jsonPath("$.locked").value(false))
                .andExpect(jsonPath("$.failedLoginAttempts").value(0));

        User unlocked = reloadTarget();
        assertFalse(unlocked.isLocked());
        assertEquals(0, unlocked.getFailedLoginAttempts());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(target.getUsername(), PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isString());

        assertTrue(auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc(
                "User", target.getId().toString()).stream()
                .anyMatch(log -> "USER_UNLOCKED".equals(log.getAction())
                        && "SUCCESS".equals(log.getOutcome())));
        assertTrue(auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc(
                "User", target.getId().toString()).stream()
                .anyMatch(log -> "LOGIN".equals(log.getAction())
                        && "SUCCESS".equals(log.getOutcome())
                        && target.getUsername().equals(log.getActorUsername())
                        && target.getId().equals(log.getActorId())));
    }

    @Test
    void unlockUnknownUserReturnsNotFound() throws Exception {
        mockMvc.perform(post("/api/admin/users/{id}/unlock", UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, token(admin)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void failedLoginIsAuditedWithoutSucceeding() throws Exception {
        badLogin(target.getUsername());

        assertTrue(auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc(
                "User", target.getId().toString()).stream()
                .anyMatch(log -> "LOGIN_FAILED".equals(log.getAction())
                        && "FAILURE".equals(log.getOutcome())
                        && target.getUsername().equals(log.getActorUsername())
                        && target.getId().equals(log.getActorId())
                        && log.getDetails() != null
                        && log.getDetails().contains(target.getUsername())));
    }

    @Test
    void disabledAndUnknownUsersDoNotChangeFailureCounts() throws Exception {
        User disabled = TestFixture.user(userRepository, passwordEncoder, "lockout-disabled", Role.CUSTOMER);
        disabled.setEnabled(false);
        userRepository.save(disabled);
        try {
            attemptLogin(disabled.getUsername(), PASSWORD).andExpect(status().isUnauthorized());
            assertEquals(0, userRepository.findById(disabled.getId()).orElseThrow().getFailedLoginAttempts());

            badLogin(unknownUsername);
            assertEquals(0, reloadTarget().getFailedLoginAttempts());
        } finally {
            userRepository.deleteById(disabled.getId());
        }
    }

    private void badLogin(String username) throws Exception {
        attemptLogin(username, "Wrong@12345").andExpect(status().isUnauthorized());
    }

    private org.springframework.test.web.servlet.ResultActions attemptLogin(String username, String password)
            throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(username, password)));
    }

    private String body(String username, String password) throws Exception {
        return objectMapper.writeValueAsString(Map.of("username", username, "password", password));
    }

    private String genericBody(String response) throws Exception {
        var json = objectMapper.readTree(response);
        return json.get("status") + "|" + json.get("error") + "|" + json.get("message");
    }

    private User reloadTarget() {
        return userRepository.findById(target.getId()).orElseThrow();
    }

    private String token(User user) {
        AuthenticatedUser principal = new AuthenticatedUser(user.getId(), user.getUsername(),
                user.getPasswordHash(), user.getRole(), user.isEnabled(), user.isLocked());
        return "Bearer " + jwtService.generateToken(principal);
    }
}
