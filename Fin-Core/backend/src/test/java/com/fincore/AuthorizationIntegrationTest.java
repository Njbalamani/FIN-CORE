package com.fincore;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fincore.domain.*;
import com.fincore.repository.*;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthorizationIntegrationTest {
    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired BankAccountRepository bankAccountRepository;
    @Autowired LedgerAccountRepository ledgerAccountRepository;
    @Autowired FinancialTransactionRepository transactionRepository;
    @Autowired LedgerEntryRepository ledgerEntryRepository;
    @Autowired RiskAssessmentRepository riskAssessmentRepository;
    @Autowired InvestigationCaseRepository investigationCaseRepository;
    @Autowired AuditLogRepository auditLogRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JwtService jwtService;

    private User customerUser;
    private User auditor;
    private User officer;
    private User bankAdmin;
    private BankAccount account;

    @BeforeEach
    void setUp() {
        TestFixture.ensureLedger(ledgerAccountRepository);
        customerUser = TestFixture.user(userRepository, passwordEncoder, "auth-customer", Role.CUSTOMER);
        auditor = TestFixture.user(userRepository, passwordEncoder, "auth-auditor", Role.AUDITOR);
        officer = TestFixture.user(userRepository, passwordEncoder, "auth-officer", Role.FINANCIAL_OFFICER);
        bankAdmin = TestFixture.user(userRepository, passwordEncoder, "auth-bankadmin", Role.BANK_ADMIN);
        Customer customer = TestFixture.customer(customerRepository, customerUser, "AUTH");
        account = TestFixture.account(bankAccountRepository, customer, AccountType.SAVINGS, "1000000");
    }

    @AfterEach
    void tearDown() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void customerJwtCannotCreateUsersOrReadAdminEndpoints() throws Exception {
        String username = "auth-created-" + UUID.randomUUID().toString().substring(0, 8);
        String body = "{\"username\":\"" + username + "\",\"email\":\"" + username + "@test.local\","
                + "\"password\":\"Test@12345\",\"fullName\":\"Blocked User\",\"role\":\"CUSTOMER\"}";

        mockMvc.perform(post("/api/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, token(customerUser))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/audit").header(HttpHeaders.AUTHORIZATION, token(customerUser)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/ledger-balances").header(HttpHeaders.AUTHORIZATION, token(customerUser)))
                .andExpect(status().isForbidden());

        assertTrue(userRepository.findByUsername(username).isEmpty());
    }

    @Test
    void bankAdminJwtCanCreateUserAndCreationIsAudited() throws Exception {
        String username = "auth-made-" + UUID.randomUUID().toString().substring(0, 8);
        String body = "{\"username\":\"" + username + "\",\"email\":\"" + username + "@test.local\","
                + "\"password\":\"Test@12345\",\"fullName\":\"Allowed User\",\"role\":\"CUSTOMER\"}";

        mockMvc.perform(post("/api/admin/users")
                        .header(HttpHeaders.AUTHORIZATION, token(bankAdmin))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(username))
                .andExpect(jsonPath("$.role").value("CUSTOMER"));

        User created = userRepository.findByUsername(username).orElseThrow();
        assertTrue(auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc(
                "User", created.getId().toString()).stream()
                .anyMatch(log -> log.getAction().equals("USER_CREATED")
                        && bankAdmin.getUsername().equals(log.getActorUsername())));
    }

    @Test
    void customerAndAuditorJwtCannotMutateRiskCaseButOfficerCan() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        FinancialTransaction transaction = transactionRepository.save(FinancialTransaction.builder()
                .reference("AUTH-TX-" + suffix)
                .idempotencyKey("auth-case-tx-" + suffix)
                .type(TransactionType.DEPOSIT)
                .status(TransactionStatus.POSTED)
                .amount(new BigDecimal("30000.00"))
                .fee(BigDecimal.ZERO.setScale(2))
                .currency("USD")
                .description("Case source transaction")
                .category("TEST")
                .initiatedBy(officer)
                .build());
        RiskAssessment assessment = riskAssessmentRepository.save(RiskAssessment.builder()
                .transaction(transaction)
                .score(80)
                .level(RiskLevel.HIGH)
                .indicators("HIGH_VALUE_TRANSACTION")
                .modelVersion("auth-test")
                .build());
        InvestigationCase investigationCase = investigationCaseRepository.save(InvestigationCase.builder()
                .caseNumber("AUTH-CASE-" + suffix)
                .riskAssessment(assessment)
                .status(CaseStatus.OPEN)
                .priority(CasePriority.HIGH)
                .openedBy("risk-engine")
                .openedAt(Instant.now())
                .notes("Initial notes")
                .build());
        String patch = "{\"status\":\"RESOLVED\",\"assignedTo\":\"officer-review\","
                + "\"notes\":\"Reviewed through the API\"}";

        mockMvc.perform(patch("/api/risk/cases/{id}", investigationCase.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(customerUser))
                        .contentType(MediaType.APPLICATION_JSON).content(patch))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/risk/cases/{id}", investigationCase.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(auditor))
                        .contentType(MediaType.APPLICATION_JSON).content(patch))
                .andExpect(status().isForbidden());

        InvestigationCase unchanged = investigationCaseRepository.findById(investigationCase.getId()).orElseThrow();
        assertEquals(CaseStatus.OPEN, unchanged.getStatus());
        assertEquals("Initial notes", unchanged.getNotes());
        assertNull(unchanged.getClosedAt());

        long auditsBefore = auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc(
                "InvestigationCase", investigationCase.getId().toString()).size();
        mockMvc.perform(patch("/api/risk/cases/{id}", investigationCase.getId())
                        .header(HttpHeaders.AUTHORIZATION, token(officer))
                        .contentType(MediaType.APPLICATION_JSON).content(patch))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.assignedTo").value("officer-review"));

        InvestigationCase updated = investigationCaseRepository.findById(investigationCase.getId()).orElseThrow();
        assertEquals(CaseStatus.RESOLVED, updated.getStatus());
        assertNotNull(updated.getClosedAt());
        assertEquals("Reviewed through the API", updated.getNotes());
        assertTrue(auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc(
                "InvestigationCase", investigationCase.getId().toString()).size() > auditsBefore);
    }

    @Test
    void customerJwtCannotReverseTransactionButOfficerCan() throws Exception {
        String key = "auth-deposit-" + UUID.randomUUID();
        String depositBody = "{\"idempotencyKey\":\"" + key + "\","
                + "\"sourceAccountNumber\":\"" + account.getAccountNumber() + "\","
                + "\"targetAccountNumber\":\"" + account.getAccountNumber() + "\","
                + "\"amount\":500.00,\"description\":\"RBAC deposit\",\"category\":\"TEST\"}";
        String response = mockMvc.perform(post("/api/transactions/deposit")
                        .header(HttpHeaders.AUTHORIZATION, token(officer))
                        .contentType(MediaType.APPLICATION_JSON).content(depositBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("POSTED"))
                .andReturn().getResponse().getContentAsString();
        String reference = new ObjectMapper().readTree(response).get("reference").asText();

        mockMvc.perform(post("/api/transactions/{reference}/reverse", reference)
                        .param("reason", "Customer attempt")
                        .header(HttpHeaders.AUTHORIZATION, token(customerUser)))
                .andExpect(status().isForbidden());

        assertEquals(TransactionStatus.POSTED, transactionRepository.findByReference(reference).orElseThrow().getStatus());
        assertEquals(0, bankAccountRepository.findById(account.getId()).orElseThrow().getBalance()
                .compareTo(new BigDecimal("500.00")));

        mockMvc.perform(post("/api/transactions/{reference}/reverse", reference)
                        .param("reason", "Officer approved")
                        .header(HttpHeaders.AUTHORIZATION, token(officer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("POSTED"))
                .andExpect(jsonPath("$.description").value(org.hamcrest.Matchers.containsString("Reversal of")));

        assertEquals(TransactionStatus.REVERSED, transactionRepository.findByReference(reference).orElseThrow().getStatus());
        assertEquals(0, bankAccountRepository.findById(account.getId()).orElseThrow().getBalance()
                .compareTo(BigDecimal.ZERO.setScale(2)));
    }

    @Test
    void invalidTransactionPayloadsAreRejectedWithValidationErrors() throws Exception {
        String zeroKey = "auth-zero-" + UUID.randomUUID();
        mockMvc.perform(post("/api/transactions/deposit")
                        .header(HttpHeaders.AUTHORIZATION, token(officer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(depositBody(zeroKey, "0.00")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.validationErrors.amount").exists());

        mockMvc.perform(post("/api/transactions/deposit")
                        .header(HttpHeaders.AUTHORIZATION, token(officer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceAccountNumber\":\"" + account.getAccountNumber() + "\","
                                + "\"targetAccountNumber\":\"" + account.getAccountNumber() + "\","
                                + "\"amount\":10.00}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.idempotencyKey").exists());

        assertTrue(transactionRepository.findByIdempotencyKey(zeroKey).isEmpty());
    }

    @Test
    void duplicateIdempotencyKeyWithDifferentPayloadReturnsConflictViaHttp() throws Exception {
        String key = "auth-conflict-" + UUID.randomUUID();
        mockMvc.perform(post("/api/transactions/deposit")
                        .header(HttpHeaders.AUTHORIZATION, token(officer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(depositBody(key, "100.00")))
                .andExpect(status().isOk());
        long transactionsBefore = transactionRepository.count();
        long entriesBefore = ledgerEntryRepository.count();

        mockMvc.perform(post("/api/transactions/deposit")
                        .header(HttpHeaders.AUTHORIZATION, token(officer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(depositBody(key, "200.00")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("CONFLICT"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("different request")));

        assertEquals(transactionsBefore, transactionRepository.count());
        assertEquals(entriesBefore, ledgerEntryRepository.count());
        assertTrue(transactionRepository.findByIdempotencyKey(key).isPresent());
    }

    private String depositBody(String key, String amount) {
        return "{\"idempotencyKey\":\"" + key + "\","
                + "\"sourceAccountNumber\":\"" + account.getAccountNumber() + "\","
                + "\"targetAccountNumber\":\"" + account.getAccountNumber() + "\","
                + "\"amount\":" + amount + ",\"description\":\"Validation\",\"category\":\"TEST\"}";
    }

    private String token(User user) {
        AuthenticatedUser principal = new AuthenticatedUser(user.getId(), user.getUsername(),
                user.getPasswordHash(), user.getRole(), user.isEnabled(), user.isLocked());
        return "Bearer " + jwtService.generateToken(principal);
    }
}
