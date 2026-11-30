package com.fincore;

import com.fincore.domain.Role;
import com.fincore.domain.User;
import com.fincore.repository.UserRepository;
import com.fincore.security.JwtService;
import com.fincore.service.AuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityIntegrationTest {
    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        if (userRepository.findByUsername("admin").isEmpty()) {
            userRepository.save(User.builder()
                    .username("admin")
                    .email("admin@test.local")
                    .passwordHash(passwordEncoder.encode("Test@12345"))
                    .fullName("Test Administrator")
                    .role(Role.SUPER_ADMIN)
                    .enabled(true)
                    .locked(false)
                    .mfaEnabled(false)
                    .failedLoginAttempts(0)
                    .build());
        }
    }

    @Test
    void unauthenticatedRequestIsRejected() throws Exception {
        mockMvc.perform(get("/api/accounts"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "customer", roles = "CUSTOMER")
    void customerCannotAccessAdministration() throws Exception {
        mockMvc.perform(get("/api/admin/users"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin", roles = "SUPER_ADMIN")
    void superAdministratorCanAccessAdministration() throws Exception {
        mockMvc.perform(get("/api/admin/users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    @WithMockUser(username = "customer", roles = "CUSTOMER")
    void customerCannotCreateAccounts() throws Exception {
        mockMvc.perform(post("/api/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":\"" + UUID.randomUUID()
                                + "\",\"accountType\":\"SAVINGS\",\"branchCode\":\"TEST\","
                                + "\"dailyLimit\":1000,\"monthlyLimit\":10000}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void loginReturnsJwtToken() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"Test@12345\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isString())
                .andExpect(jsonPath("$.role").value("SUPER_ADMIN"));
    }

    @Test
    @WithMockUser(username = "customer", roles = "CUSTOMER")
    void auditorOnlyEndpointsRejectCustomers() throws Exception {
        mockMvc.perform(get("/api/ledger/accounts"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "customer", roles = "CUSTOMER")
    void customerCannotAccessGlobalAnalyticsOrTrialBalance() throws Exception {
        mockMvc.perform(get("/api/analytics"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/reports/trial-balance"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/ledger/trial-balance"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "auditor", roles = "AUDITOR")
    void bankOpsCanAccessAnalyticsAndTrialBalanceButNotAdminDiagnostics() throws Exception {
        mockMvc.perform(get("/api/analytics"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/reports/trial-balance"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/ledger/trial-balance"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/actuator/metrics"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin", roles = "SUPER_ADMIN")
    void adminCanAccessOpenApiAndActuatorDiagnostics() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/actuator/metrics"))
                .andExpect(status().isOk());
    }

    @Test
    void healthProbesRemainPublic() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk());
    }

    @Test
    void jwtServiceRejectsShortAndPlaceholderSecrets() {
        assertThrows(IllegalStateException.class, () -> new JwtService("short", 120));
        assertThrows(IllegalStateException.class,
                () -> new JwtService("replace-with-a-random-32-plus-character-secret", 120));
    }
}
