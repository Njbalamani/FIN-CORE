package com.fincore;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fincore.domain.AccountType;
import com.fincore.domain.BankAccount;
import com.fincore.domain.Customer;
import com.fincore.domain.KycStatus;
import com.fincore.domain.Role;
import com.fincore.domain.User;
import com.fincore.repository.BankAccountRepository;
import com.fincore.repository.CustomerRepository;
import com.fincore.repository.FinancialTransactionRepository;
import com.fincore.repository.LedgerAccountRepository;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MoneyMovementAuthorizationIntegrationTest {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired BankAccountRepository bankAccountRepository;
    @Autowired LedgerAccountRepository ledgerAccountRepository;
    @Autowired FinancialTransactionRepository transactionRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JwtService jwtService;

    @BeforeEach
    void setUp() {
        TestFixture.ensureLedger(ledgerAccountRepository);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void verifiedCustomerCanMoveMoneyBetweenOwnAccounts() throws Exception {
        User owner = customerUser("own");
        Customer customer = TestFixture.customer(customerRepository, owner, "OWN");
        BankAccount source = account(customer, AccountType.SAVINGS);
        BankAccount target = account(customer, AccountType.CURRENT);

        String depositResponse = postJson("/api/transactions/deposit", owner,
                depositBody(source.getAccountNumber(), "1000.00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("POSTED"))
                .andReturn().getResponse().getContentAsString();
        String depositReference = OBJECT_MAPPER.readTree(depositResponse).get("reference").asText();
        assertEquals("POSTED", transactionRepository.findByReference(depositReference).orElseThrow()
                .getStatus().name());

        postJson("/api/transactions/transfer", owner,
                transferBody(source.getAccountNumber(), target.getAccountNumber(), "400.00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("POSTED"));
        postJson("/api/payments", owner,
                paymentBody(source.getAccountNumber(), target.getAccountNumber(), "100.00", false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        assertEquals(0, balance(source).compareTo(new BigDecimal("499.50")));
        assertEquals(0, balance(target).compareTo(new BigDecimal("500.00")));

        BigDecimal sourceBeforeDecline = balance(source);
        BigDecimal targetBeforeDecline = balance(target);
        postJson("/api/payments", owner,
                paymentBody(source.getAccountNumber(), target.getAccountNumber(), "50.00", true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"));
        assertEquals(0, balance(source).compareTo(sourceBeforeDecline));
        assertEquals(0, balance(target).compareTo(targetBeforeDecline));
    }

    @Test
    void customerCannotDebitOrCreditAnotherCustomersAccounts() throws Exception {
        User owner = customerUser("debit");
        Customer ownerCustomer = TestFixture.customer(customerRepository, owner, "DEB");
        BankAccount ownAccount = account(ownerCustomer, AccountType.SAVINGS);
        User other = customerUser("credit");
        Customer otherCustomer = TestFixture.customer(customerRepository, other, "CRE");
        BankAccount otherAccount = account(otherCustomer, AccountType.SAVINGS);
        User officer = TestFixture.user(userRepository, passwordEncoder, "money-officer", Role.FINANCIAL_OFFICER);

        postJson("/api/transactions/deposit", officer, depositBody(ownAccount.getAccountNumber(), "1000.00"))
                .andExpect(status().isOk());

        BigDecimal ownBefore = balance(ownAccount);
        BigDecimal otherBefore = balance(otherAccount);
        long transactionsBefore = transactionRepository.count();

        postJson("/api/transactions/transfer", owner,
                transferBody(ownAccount.getAccountNumber(), otherAccount.getAccountNumber(), "100.00"))
                .andExpect(status().isForbidden());
        postJson("/api/transactions/withdraw", owner, withdrawBody(otherAccount.getAccountNumber(), "100.00"))
                .andExpect(status().isForbidden());
        postJson("/api/transactions/deposit", owner, depositBody(otherAccount.getAccountNumber(), "100.00"))
                .andExpect(status().isForbidden());
        postJson("/api/payments", owner,
                paymentBody(ownAccount.getAccountNumber(), otherAccount.getAccountNumber(), "100.00", false))
                .andExpect(status().isForbidden());

        assertEquals(0, balance(ownAccount).compareTo(ownBefore));
        assertEquals(0, balance(otherAccount).compareTo(otherBefore));
        assertEquals(transactionsBefore, transactionRepository.count());
    }

    @Test
    void pendingKycCustomerCannotMoveFunds() throws Exception {
        User pendingUser = customerUser("pending");
        Customer pending = TestFixture.customer(customerRepository, pendingUser, "PND");
        pending.setKycStatus(KycStatus.PENDING);
        pending.setVerificationStatus(KycStatus.PENDING);
        customerRepository.save(pending);
        BankAccount source = account(pending, AccountType.SAVINGS);
        BankAccount target = account(pending, AccountType.CURRENT);
        long transactionsBefore = transactionRepository.count();

        postJson("/api/transactions/deposit", pendingUser, depositBody(source.getAccountNumber(), "500.00"))
                .andExpect(status().isForbidden());
        postJson("/api/transactions/withdraw", pendingUser, withdrawBody(source.getAccountNumber(), "100.00"))
                .andExpect(status().isForbidden());
        postJson("/api/transactions/transfer", pendingUser,
                transferBody(source.getAccountNumber(), target.getAccountNumber(), "100.00"))
                .andExpect(status().isForbidden());
        postJson("/api/payments", pendingUser,
                paymentBody(source.getAccountNumber(), target.getAccountNumber(), "100.00", false))
                .andExpect(status().isForbidden());

        assertEquals(0, balance(source).compareTo(BigDecimal.ZERO.setScale(2)));
        assertEquals(0, balance(target).compareTo(BigDecimal.ZERO.setScale(2)));
        assertEquals(transactionsBefore, transactionRepository.count());
    }

    @Test
    void staffCanMoveAndReverseFundsAcrossCustomers() throws Exception {
        User officer = TestFixture.user(userRepository, passwordEncoder, "staff-money-officer",
                Role.FINANCIAL_OFFICER);
        User firstUser = customerUser("staffa");
        Customer firstCustomer = TestFixture.customer(customerRepository, firstUser, "STA");
        BankAccount source = account(firstCustomer, AccountType.SAVINGS);
        User secondUser = customerUser("staffb");
        Customer secondCustomer = TestFixture.customer(customerRepository, secondUser, "STB");
        BankAccount target = account(secondCustomer, AccountType.SAVINGS);

        postJson("/api/transactions/deposit", officer, depositBody(source.getAccountNumber(), "1000.00"))
                .andExpect(status().isOk());
        String transferResponse = postJson("/api/transactions/transfer", officer,
                transferBody(source.getAccountNumber(), target.getAccountNumber(), "200.00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("POSTED"))
                .andReturn().getResponse().getContentAsString();
        String transferReference = OBJECT_MAPPER.readTree(transferResponse).get("reference").asText();
        postJson("/api/payments", officer,
                paymentBody(source.getAccountNumber(), target.getAccountNumber(), "100.00", false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        mockMvc.perform(post("/api/transactions/{reference}/reverse", transferReference)
                        .param("reason", "Staff correction")
                        .header(HttpHeaders.AUTHORIZATION, token(officer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("POSTED"));

        assertEquals(0, balance(source).compareTo(new BigDecimal("899.90")));
        assertEquals(0, balance(target).compareTo(new BigDecimal("100.00")));
    }

    private User customerUser(String prefix) {
        return TestFixture.user(userRepository, passwordEncoder, prefix + "-customer", Role.CUSTOMER);
    }

    private BankAccount account(Customer customer, AccountType type) {
        return TestFixture.account(bankAccountRepository, customer, type, "1000000");
    }

    private BigDecimal balance(BankAccount account) {
        return bankAccountRepository.findById(account.getId()).orElseThrow().getBalance();
    }

    private ResultActions postJson(String path, User user, String body) throws Exception {
        return mockMvc.perform(post(path)
                .header(HttpHeaders.AUTHORIZATION, token(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String depositBody(String accountNumber, String amount) {
        return "{\"idempotencyKey\":\"" + key("dep") + "\","
                + "\"sourceAccountNumber\":\"" + accountNumber + "\","
                + "\"targetAccountNumber\":\"" + accountNumber + "\","
                + "\"amount\":" + amount + ",\"description\":\"Authorization test\",\"category\":\"TEST\"}";
    }

    private String transferBody(String source, String target, String amount) {
        return "{\"idempotencyKey\":\"" + key("trf") + "\","
                + "\"sourceAccountNumber\":\"" + source + "\","
                + "\"targetAccountNumber\":\"" + target + "\","
                + "\"amount\":" + amount + ",\"description\":\"Authorization test\",\"category\":\"TEST\"}";
    }

    private String withdrawBody(String accountNumber, String amount) {
        return "{\"idempotencyKey\":\"" + key("wd") + "\","
                + "\"sourceAccountNumber\":\"" + accountNumber + "\","
                + "\"targetAccountNumber\":\"" + accountNumber + "\","
                + "\"amount\":" + amount + ",\"description\":\"Authorization test\",\"category\":\"TEST\"}";
    }

    private String paymentBody(String source, String target, String amount, boolean decline) {
        return "{\"idempotencyKey\":\"" + (decline ? "fail-" : "") + key("pay") + "\","
                + "\"sourceAccountNumber\":\"" + source + "\","
                + "\"targetAccountNumber\":\"" + target + "\","
                + "\"amount\":" + amount + ",\"method\":\"BANK_TRANSFER\","
                + "\"description\":\"Authorization test\"}";
    }

    private String key(String prefix) {
        return prefix + "-" + UUID.randomUUID();
    }

    private String token(User user) {
        AuthenticatedUser principal = new AuthenticatedUser(user.getId(), user.getUsername(),
                user.getPasswordHash(), user.getRole(), user.isEnabled(), user.isLocked());
        return "Bearer " + jwtService.generateToken(principal);
    }
}
