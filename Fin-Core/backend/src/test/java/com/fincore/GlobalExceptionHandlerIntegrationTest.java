package com.fincore;

import com.fincore.domain.Role;
import com.fincore.domain.User;
import com.fincore.repository.UserRepository;
import com.fincore.security.AuthenticatedUser;
import com.fincore.security.JwtService;
import com.fincore.web.GlobalExceptionHandler;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.SQLException;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GlobalExceptionHandlerIntegrationTest {
    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JwtService jwtService;
    @Autowired GlobalExceptionHandler exceptionHandler;

    private User officer;

    @BeforeEach
    void setUp() {
        officer = TestFixture.user(userRepository, passwordEncoder, "handler-officer", Role.FINANCIAL_OFFICER);
    }

    @Test
    void malformedJsonReturnsApiValidationError() throws Exception {
        mockMvc.perform(post("/api/transactions/deposit")
                        .header(HttpHeaders.AUTHORIZATION, token(officer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idempotencyKey\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.validationErrors.body").value("Malformed request body"));
    }

    @Test
    void invalidEnumQueryParameterReturnsApiValidationError() throws Exception {
        mockMvc.perform(patch("/api/accounts/{accountNumber}/status", "MISSING-ACCOUNT")
                        .param("status", "NOT_A_STATUS")
                        .header(HttpHeaders.AUTHORIZATION, token(officer)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.validationErrors.status").value("Invalid value"));
    }

    @Test
    void missingRequiredParameterReturnsApiValidationError() throws Exception {
        mockMvc.perform(post("/api/transactions/{reference}/reverse", "MISSING-TX")
                        .header(HttpHeaders.AUTHORIZATION, token(officer)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.validationErrors.reason").value("Required parameter is missing"));
    }

    @Test
    void constraintViolationReturnsApiValidationError() {
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = exceptionHandler
                .handleConstraintViolation(new ConstraintViolationException("Invalid", Set.of()));

        assertEquals(400, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals("VALIDATION_ERROR", response.getBody().error());
    }

    @Test
    void dataIntegritySqlStatesMapToConflictAndValidationErrors() {
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> duplicate = exceptionHandler.handleIntegrity(
                new DataIntegrityViolationException("duplicate", new SQLException("duplicate", "23505")));
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> check = exceptionHandler.handleIntegrity(
                new DataIntegrityViolationException("check", new SQLException("check", "23514")));
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> required = exceptionHandler.handleIntegrity(
                new DataIntegrityViolationException("required", new SQLException("required", "23502")));

        assertEquals(409, duplicate.getStatusCode().value());
        assertEquals("CONFLICT", duplicate.getBody().error());
        assertEquals(400, check.getStatusCode().value());
        assertEquals("VALIDATION_ERROR", check.getBody().error());
        assertEquals(400, required.getStatusCode().value());
        assertEquals("VALIDATION_ERROR", required.getBody().error());
    }

    @Test
    void unexpectedErrorReturnsCorrelationIdWithoutInternals() {
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> response = exceptionHandler
                .handleUnexpected(new IllegalStateException("jdbc:postgresql://secret-host/fincore"));

        assertEquals(500, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals("INTERNAL_ERROR", response.getBody().error());
        assertTrue(response.getBody().validationErrors().containsKey("correlationId"));
        assertFalse(response.getBody().message().contains("secret-host"));
    }

    private String token(User user) {
        AuthenticatedUser principal = new AuthenticatedUser(user.getId(), user.getUsername(),
                user.getPasswordHash(), user.getRole(), user.isEnabled(), user.isLocked());
        return "Bearer " + jwtService.generateToken(principal);
    }
}
