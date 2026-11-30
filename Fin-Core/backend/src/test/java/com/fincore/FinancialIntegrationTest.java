package com.fincore;

import com.fincore.domain.*;
import com.fincore.dto.ReconciliationRequest;
import com.fincore.dto.TransactionResponse;
import com.fincore.repository.*;
import com.fincore.service.*;
import com.fincore.security.AuthenticatedUser;
import com.fincore.web.FinanceException;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class FinancialIntegrationTest {
    @Autowired LedgerAccountRepository ledgerAccountRepository;
    @Autowired UserRepository userRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired BankAccountRepository bankAccountRepository;
    @Autowired FinancialTransactionRepository transactionRepository;
    @Autowired LedgerEntryRepository ledgerEntryRepository;
    @Autowired ReconciliationRepository reconciliationRepository;
    @Autowired ReconciliationEntryRepository reconciliationEntryRepository;
    @Autowired AuditLogRepository auditLogRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired TransactionService transactionService;
    @Autowired LedgerService ledgerService;
    @Autowired ReconciliationService reconciliationService;
    @Autowired AccountService accountService;

    private User initiator;
    private Customer customer;
    private BankAccount source;
    private BankAccount target;

    @BeforeEach
    void setUp() {
        TestFixture.ensureLedger(ledgerAccountRepository);
        initiator = TestFixture.user(userRepository, passwordEncoder, "initiator", Role.FINANCIAL_OFFICER);
        customer = TestFixture.customer(customerRepository, initiator, "CUS");
        source = TestFixture.account(bankAccountRepository, customer, AccountType.SAVINGS, "1000000");
        target = TestFixture.account(bankAccountRepository, customer, AccountType.CURRENT, "1000000");
    }

    @AfterEach
    void tearDown() {
        org.springframework.test.util.ReflectionTestUtils.setField(reconciliationService, "mismatchRate", BigDecimal.ZERO);
        SecurityContextHolder.clearContext();
    }

    @Test
    void accountCreationStartsWithZeroBalanceAndCustomerLedgerAccount() {
        var created = accountService.create(new com.fincore.dto.CreateAccountRequest(customer.getId(),
                AccountType.BUSINESS, "TEST", new BigDecimal("10000.00"), new BigDecimal("100000.00")));
        assertEquals(0, created.balance().compareTo(BigDecimal.ZERO));
        assertEquals("ACTIVE", created.status());
        assertTrue(ledgerAccountRepository.findByCode("CUST-" + created.accountNumber()).isPresent());
    }

    @Test
    void depositPostsBalancedDoubleEntryAndUpdatesBalance() {
        String key = "deposit-" + UUID.randomUUID();
        TransactionResponse response = transactionService.execute(TransactionType.DEPOSIT, null,
                source.getAccountNumber(), new BigDecimal("1000.00"), key, "Test deposit", "TEST", initiator);

        assertEquals("POSTED", response.status());
        assertEquals(0, reload(source).getBalance().compareTo(new BigDecimal("1000.00")));
        assertTrue(ledgerService.verifyTransaction(UUID.fromString(response.id().toString())).balanced());
        List<LedgerEntry> entries = ledgerEntryRepository.findByTransactionId(UUID.fromString(response.id().toString()));
        assertEquals(2, entries.size());
        assertEquals(0, entries.stream().filter(e -> e.getDirection() == EntryDirection.DEBIT)
                .map(LedgerEntry::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add)
                .compareTo(new BigDecimal("1000.00")));
    }

    @Test
    void withdrawalAndTransferMaintainBalancedLedgers() {
        String depositKey = "deposit-" + UUID.randomUUID();
        transactionService.execute(TransactionType.DEPOSIT, null, source.getAccountNumber(),
                new BigDecimal("5000.00"), depositKey, "Funding", "TEST", initiator);
        TransactionResponse withdrawal = transactionService.execute(TransactionType.WITHDRAWAL,
                source.getAccountNumber(), null, new BigDecimal("1000.00"), "withdraw-" + UUID.randomUUID(),
                "Cash", "TEST", initiator);
        TransactionResponse transfer = transactionService.execute(TransactionType.TRANSFER,
                source.getAccountNumber(), target.getAccountNumber(), new BigDecimal("2000.00"),
                "transfer-" + UUID.randomUUID(), "Transfer", "TEST", initiator);

        assertTrue(ledgerService.verifyTransaction(UUID.fromString(withdrawal.id().toString())).balanced());
        assertTrue(ledgerService.verifyTransaction(UUID.fromString(transfer.id().toString())).balanced());
        BigDecimal fee = new BigDecimal("2.50");
        assertEquals(0, reload(source).getBalance()
                .compareTo(new BigDecimal("5000.00").subtract(new BigDecimal("1000.00"))
                        .subtract(new BigDecimal("2000.00")).subtract(fee)));
        assertEquals(0, reload(target).getBalance().compareTo(new BigDecimal("2000.00")));
    }

    @Test
    void insufficientFundsRollsBackTransactionAndLedger() {
        long entriesBefore = ledgerEntryRepository.count();
        BigDecimal balanceBefore = reload(source).getBalance();
        FinanceException exception = assertThrows(FinanceException.class, () ->
                transactionService.execute(TransactionType.WITHDRAWAL, source.getAccountNumber(), null,
                        new BigDecimal("500.00"), "rollback-" + UUID.randomUUID(), "Overdraw", "TEST", initiator));
        assertTrue(exception.getMessage().contains("Insufficient funds"));
        assertEquals(entriesBefore, ledgerEntryRepository.count());
        assertEquals(0, reload(source).getBalance().compareTo(balanceBefore));
    }

    @Test
    void idempotencyKeyPreventsDuplicateFinancialOperations() {
        String key = "idem-" + UUID.randomUUID();
        TransactionResponse first = transactionService.execute(TransactionType.DEPOSIT, null,
                source.getAccountNumber(), new BigDecimal("750.00"), key, "Idempotent", "TEST", initiator);
        TransactionResponse second = transactionService.execute(TransactionType.DEPOSIT, null,
                source.getAccountNumber(), new BigDecimal("750.00"), key, "Idempotent", "TEST", initiator);
        assertEquals(first.reference(), second.reference());
        assertEquals(1, transactionRepository.findByIdempotencyKey(key).map(tx -> 1).orElse(0));
        assertEquals(0, reload(source).getBalance().compareTo(new BigDecimal("750.00")));
    }

    @Test
    void concurrentWithdrawalsCannotOverdrawAccount() throws Exception {
        transactionService.execute(TransactionType.DEPOSIT, null, source.getAccountNumber(),
                new BigDecimal("100.00"), "concurrent-fund-" + UUID.randomUUID(), "Funding", "TEST", initiator);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int index = 0; index < 2; index++) {
            String key = "concurrent-" + UUID.randomUUID();
            results.add(executor.submit(() -> {
                start.await();
                try {
                    transactionService.execute(TransactionType.WITHDRAWAL, source.getAccountNumber(), null,
                            new BigDecimal("80.00"), key, "Concurrent", "TEST", initiator);
                    return true;
                } catch (RuntimeException exception) {
                    return false;
                }
            }));
        }
        start.countDown();
        int successes = 0;
        for (Future<Boolean> result : results) {
            if (result.get(30, TimeUnit.SECONDS)) {
                successes++;
            }
        }
        executor.shutdownNow();
        assertEquals(1, successes);
        assertEquals(0, reload(source).getBalance().compareTo(new BigDecimal("19.96")));
    }

    @Test
    void concurrentOppositeDirectionTransfersDoNotDeadlock() throws Exception {
        transactionService.execute(TransactionType.DEPOSIT, null, source.getAccountNumber(),
                new BigDecimal("2000.00"), "deadlock-fund-a-" + UUID.randomUUID(), "Funding", "TEST", initiator);
        transactionService.execute(TransactionType.DEPOSIT, null, target.getAccountNumber(),
                new BigDecimal("2000.00"), "deadlock-fund-b-" + UUID.randomUUID(), "Funding", "TEST", initiator);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Boolean> forward = executor.submit(() -> {
                start.await();
                try {
                    transactionService.execute(TransactionType.TRANSFER, source.getAccountNumber(),
                            target.getAccountNumber(), new BigDecimal("100.00"),
                            "deadlock-forward-" + UUID.randomUUID(), "Transfer", "TEST", initiator);
                    return true;
                } catch (RuntimeException exception) {
                    return false;
                }
            });
            Future<Boolean> backward = executor.submit(() -> {
                start.await();
                try {
                    transactionService.execute(TransactionType.TRANSFER, target.getAccountNumber(),
                            source.getAccountNumber(), new BigDecimal("100.00"),
                            "deadlock-backward-" + UUID.randomUUID(), "Transfer", "TEST", initiator);
                    return true;
                } catch (RuntimeException exception) {
                    return false;
                }
            });
            start.countDown();
            assertTrue(forward.get(30, TimeUnit.SECONDS));
            assertTrue(backward.get(30, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
        assertEquals(0, reload(source).getBalance().compareTo(new BigDecimal("1999.90")));
        assertEquals(0, reload(target).getBalance().compareTo(new BigDecimal("1999.90")));
    }

    @Test
    void reversalRestoresBalancesAndKeepsLedgerBalanced() {
        String key = "reverse-" + UUID.randomUUID();
        TransactionResponse deposit = transactionService.execute(TransactionType.DEPOSIT, null,
                source.getAccountNumber(), new BigDecimal("900.00"), key, "Reversible", "TEST", initiator);
        TransactionResponse reversal = transactionService.reverse(deposit.reference(), "Test adjustment");
        assertEquals("POSTED", reversal.status());
        assertEquals(0, reload(source).getBalance().compareTo(BigDecimal.ZERO.setScale(2)));
        assertTrue(ledgerService.verifyTransaction(UUID.fromString(reversal.id().toString())).balanced());
        assertEquals("REVERSED", transactionRepository.findByReference(deposit.reference()).orElseThrow()
                .getStatus().name());
        assertEquals(reversal.reference(), transactionRepository.findByOriginalTransaction_Id(deposit.id())
                .orElseThrow().getReference());
    }

    @Test
    void reconciliationDetectsUnmatchedEntriesAndAuditsManualAdjustment() {
        String key = "recon-" + UUID.randomUUID();
        transactionService.execute(TransactionType.DEPOSIT, null, source.getAccountNumber(),
                new BigDecimal("300.00"), key, "Reconciled deposit", "TEST", initiator);
        AuthenticatedUser principal = new AuthenticatedUser(initiator.getId(), initiator.getUsername(),
                initiator.getPasswordHash(), initiator.getRole(), true, false);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                principal, null, principal.getAuthorities()));
        org.springframework.test.util.ReflectionTestUtils.setField(reconciliationService, "mismatchRate", BigDecimal.ONE);
        var result = reconciliationService.run(new ReconciliationRequest(
                Instant.now().minus(1, ChronoUnit.HOURS), Instant.now().plus(1, ChronoUnit.HOURS), "Test"));
        assertEquals("DISCREPANCY", result.get("status"));
        var reconciliationId = (UUID) result.get("id");
        var unmatched = reconciliationEntryRepository.findByReconciliationId(reconciliationId).stream()
                .filter(entry -> entry.getStatus() == ReconciliationEntryStatus.UNMATCHED).toList();
        assertFalse(unmatched.isEmpty());
        long auditsBefore = auditLogRepository.count();
        for (var entry : unmatched) {
            reconciliationService.adjust(reconciliationId, entry.getId(),
                    new com.fincore.dto.AdjustmentRequest(entry.getAmount(), "Documented write-off"));
        }
        var finalStatus = reconciliationService.summary(reconciliationId).get("status");
        assertEquals("ADJUSTED", finalStatus);
        assertTrue(auditLogRepository.count() > auditsBefore);
        assertEquals(0, reconciliationRepository.findById(reconciliationId)
                .map(value -> value.getUnmatchedCount()).orElse(-1));
    }

    private BankAccount reload(BankAccount account) {
        return bankAccountRepository.findById(account.getId()).orElseThrow();
    }
}
