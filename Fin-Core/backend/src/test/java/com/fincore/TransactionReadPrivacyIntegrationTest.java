package com.fincore;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fincore.domain.AccountType;
import com.fincore.domain.BankAccount;
import com.fincore.domain.Customer;
import com.fincore.domain.FinancialTransaction;
import com.fincore.domain.Payment;
import com.fincore.domain.PaymentMethod;
import com.fincore.domain.PaymentStatus;
import com.fincore.domain.Role;
import com.fincore.domain.TransactionStatus;
import com.fincore.domain.TransactionType;
import com.fincore.domain.User;
import com.fincore.repository.BankAccountRepository;
import com.fincore.repository.CustomerRepository;
import com.fincore.repository.FinancialTransactionRepository;
import com.fincore.repository.PaymentRepository;
import com.fincore.repository.UserRepository;
import com.fincore.security.AuthenticatedUser;
import com.fincore.security.JwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TransactionReadPrivacyIntegrationTest {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired BankAccountRepository bankAccountRepository;
    @Autowired FinancialTransactionRepository transactionRepository;
    @Autowired PaymentRepository paymentRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JwtService jwtService;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void customerCanReadOwnTransactionsBySourceOrTargetAndCannotListOthers() throws Exception {
        Party owner = party("tx-owner");
        Party other = party("tx-other");
        FinancialTransaction sourceTransaction = transaction("TS", owner.account(), null, owner.user());
        FinancialTransaction targetTransaction = transaction("TT", null, owner.account(), owner.user());
        FinancialTransaction otherTransaction = transaction("TO", other.account(), null, other.user());

        getJson("/api/transactions/" + sourceTransaction.getReference(), owner.user())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reference").value(sourceTransaction.getReference()))
                .andExpect(jsonPath("$.sourceAccountNumber").value(owner.account().getAccountNumber()))
                .andExpect(jsonPath("$.type").value("WITHDRAWAL"));
        getJson("/api/transactions/" + targetTransaction.getReference(), owner.user())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reference").value(targetTransaction.getReference()))
                .andExpect(jsonPath("$.targetAccountNumber").value(owner.account().getAccountNumber()))
                .andExpect(jsonPath("$.type").value("DEPOSIT"));

        List<String> references = references(getBody("/api/transactions/recent", owner.user()));
        assertTrue(references.contains(sourceTransaction.getReference()));
        assertTrue(references.contains(targetTransaction.getReference()));
        assertFalse(references.contains(otherTransaction.getReference()));
        assertTrue(references.size() <= 50);
    }

    @Test
    void customerCannotReadAnotherCustomersTransactionByReference() throws Exception {
        Party owner = party("tx-deny-owner");
        Party other = party("tx-deny-other");
        FinancialTransaction otherTransaction = transaction("TD", other.account(), null, other.user());

        String body = getJson("/api/transactions/" + otherTransaction.getReference(), owner.user())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"))
                .andExpect(jsonPath("$.reference").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        assertFalse(body.contains(otherTransaction.getReference()));
        assertFalse(body.contains(other.account().getAccountNumber()));
    }

    @Test
    void customerOnlySeesOwnPaymentsInRecentAndGet() throws Exception {
        Party owner = party("pay-owner");
        Party other = party("pay-other");
        FinancialTransaction ownTransaction = transaction("PS", owner.account(), null, owner.user());
        FinancialTransaction otherTransaction = transaction("PO", other.account(), null, other.user());
        Payment ownPayment = payment(ownTransaction, owner.user());
        Payment otherPayment = payment(otherTransaction, other.user());

        getJson("/api/payments/" + ownPayment.getReference(), owner.user())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reference").value(ownPayment.getReference()))
                .andExpect(jsonPath("$.transactionReference").value(ownTransaction.getReference()));

        String forbiddenBody = getJson("/api/payments/" + otherPayment.getReference(), owner.user())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"))
                .andExpect(jsonPath("$.reference").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        assertFalse(forbiddenBody.contains(otherPayment.getReference()));
        assertFalse(forbiddenBody.contains(otherTransaction.getReference()));

        List<String> references = references(getBody("/api/payments/recent", owner.user()));
        assertTrue(references.contains(ownPayment.getReference()));
        assertFalse(references.contains(otherPayment.getReference()));
        assertTrue(references.size() <= 50);
    }

    @Test
    void paymentIdempotencyKeyCannotLeakAnotherCustomersPayment() throws Exception {
        Party owner = party("idem-owner");
        Party other = party("idem-other");
        String key = "shared-" + UUID.randomUUID();
        FinancialTransaction transaction = paymentTransaction(other.account(), owner.account(), other.user(), "50.00");
        Payment otherPayment = payment(transaction, other.user(), key, "50.00", PaymentMethod.CARD);

        String body = postJson("/api/payments", owner.user(),
                paymentBody(key, owner.account().getAccountNumber(), owner.account().getAccountNumber(),
                        "50.00", PaymentMethod.BANK_TRANSFER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("CONFLICT"))
                .andExpect(jsonPath("$.reference").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        assertFalse(body.contains(otherPayment.getReference()));
        assertFalse(body.contains(other.account().getAccountNumber()));
    }

    @Test
    void paymentIdempotencyKeyRejectsDifferentRequestForSameCustomer() throws Exception {
        Party owner = party("idem-own");
        Party payee = party("idem-pay");
        String key = "changed-" + UUID.randomUUID();
        FinancialTransaction transaction = paymentTransaction(owner.account(), payee.account(), owner.user(), "50.00");
        payment(transaction, owner.user(), key, "50.00", PaymentMethod.BANK_TRANSFER);

        postJson("/api/payments", owner.user(),
                paymentBody(key, owner.account().getAccountNumber(), payee.account().getAccountNumber(),
                        "75.00", PaymentMethod.BANK_TRANSFER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("CONFLICT"));
    }

    @Test
    void nonCustomerRolesRetainFullReadAccess() throws Exception {
        Party owner = party("all-owner");
        Party other = party("all-other");
        FinancialTransaction ownerTransaction = transaction("AS", owner.account(), null, owner.user());
        FinancialTransaction otherTransaction = transaction("AO", other.account(), null, other.user());
        Payment ownerPayment = payment(ownerTransaction, owner.user());
        Payment otherPayment = payment(otherTransaction, other.user());
        List<Role> roles = List.of(Role.FINANCIAL_OFFICER, Role.AUDITOR, Role.SUPER_ADMIN);

        for (Role role : roles) {
            User staff = TestFixture.user(userRepository, passwordEncoder, "read-" + role.name().toLowerCase(), role);

            getJson("/api/transactions/" + otherTransaction.getReference(), staff)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.reference").value(otherTransaction.getReference()));
            getJson("/api/payments/" + otherPayment.getReference(), staff)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.reference").value(otherPayment.getReference()));

            List<String> transactionReferences = references(getBody("/api/transactions/recent", staff));
            assertTrue(transactionReferences.contains(ownerTransaction.getReference()));
            assertTrue(transactionReferences.contains(otherTransaction.getReference()));

            List<String> paymentReferences = references(getBody("/api/payments/recent", staff));
            assertTrue(paymentReferences.contains(ownerPayment.getReference()));
            assertTrue(paymentReferences.contains(otherPayment.getReference()));
        }
    }

    private Party party(String prefix) {
        User user = TestFixture.user(userRepository, passwordEncoder, prefix, Role.CUSTOMER);
        Customer customer = TestFixture.customer(customerRepository, user, prefix.toUpperCase());
        BankAccount account = TestFixture.account(bankAccountRepository, customer, AccountType.SAVINGS, "1000000");
        return new Party(user, customer, account);
    }

    private FinancialTransaction transaction(String prefix, BankAccount source, BankAccount target, User initiator) {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        TransactionType type = source == null ? TransactionType.DEPOSIT
                : target == null ? TransactionType.WITHDRAWAL : TransactionType.TRANSFER;
        return transactionRepository.save(FinancialTransaction.builder()
                .reference(prefix + "-" + suffix)
                .idempotencyKey("tx-" + suffix)
                .sourceAccount(source)
                .targetAccount(target)
                .type(type)
                .status(TransactionStatus.POSTED)
                .amount(new BigDecimal("100.00"))
                .fee(BigDecimal.ZERO.setScale(2))
                .currency("USD")
                .description("Read privacy test")
                .category("TEST")
                .initiatedBy(initiator)
                .postedAt(Instant.now())
                .build());
    }

    private FinancialTransaction paymentTransaction(BankAccount source, BankAccount target, User initiator,
                                                    String amount) {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        return transactionRepository.save(FinancialTransaction.builder()
                .reference("PT-" + suffix)
                .idempotencyKey("pt-" + suffix)
                .sourceAccount(source)
                .targetAccount(target)
                .type(TransactionType.PAYMENT)
                .status(TransactionStatus.POSTED)
                .amount(new BigDecimal(amount))
                .fee(BigDecimal.ZERO.setScale(2))
                .currency("USD")
                .description("Payment idempotency test")
                .category("PAYMENT")
                .initiatedBy(initiator)
                .postedAt(Instant.now())
                .build());
    }

    private Payment payment(FinancialTransaction transaction, User initiator) {
        return payment(transaction, initiator, "pay-" + UUID.randomUUID(),
                "50.00", PaymentMethod.BANK_TRANSFER);
    }

    private Payment payment(FinancialTransaction transaction, User initiator, String key, String amount,
                            PaymentMethod method) {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        return paymentRepository.save(Payment.builder()
                .reference("PY-" + suffix)
                .transaction(transaction)
                .amount(new BigDecimal(amount))
                .currency("USD")
                .method(method)
                .status(PaymentStatus.COMPLETED)
                .provider("SANDBOX_PROVIDER")
                .providerReference("prv-" + suffix)
                .idempotencyKey(key)
                .initiatedBy(initiator)
                .build());
    }

    private ResultActions getJson(String path, User user) throws Exception {
        return mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, token(user)));
    }

    private ResultActions postJson(String path, User user, String body) throws Exception {
        return mockMvc.perform(post(path)
                .header(HttpHeaders.AUTHORIZATION, token(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String paymentBody(String key, String source, String target, String amount, PaymentMethod method) {
        return "{\"idempotencyKey\":\"" + key + "\",\"sourceAccountNumber\":\"" + source
                + "\",\"targetAccountNumber\":\"" + target + "\",\"amount\":" + amount
                + ",\"method\":\"" + method.name() + "\",\"description\":\"Idempotency test\"}";
    }

    private String getBody(String path, User user) throws Exception {
        return getJson(path, user).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private List<String> references(String body) throws Exception {
        JsonNode array = OBJECT_MAPPER.readTree(body);
        List<String> references = new ArrayList<>();
        for (JsonNode node : array) {
            assertTrue(node.has("reference"));
            references.add(node.get("reference").asText());
        }
        return references;
    }

    private String token(User user) {
        AuthenticatedUser principal = new AuthenticatedUser(user.getId(), user.getUsername(),
                user.getPasswordHash(), user.getRole(), user.isEnabled(), user.isLocked());
        return "Bearer " + jwtService.generateToken(principal);
    }

    private record Party(User user, Customer customer, BankAccount account) {
    }
}
