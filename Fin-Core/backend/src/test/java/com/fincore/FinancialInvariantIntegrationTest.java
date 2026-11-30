package com.fincore;

import com.fincore.domain.*;
import com.fincore.dto.TransactionResponse;
import com.fincore.repository.*;
import com.fincore.security.AuthenticatedUser;
import com.fincore.service.*;
import com.fincore.web.FinanceException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class FinancialInvariantIntegrationTest {
    @Autowired LedgerAccountRepository ledgerAccountRepository;
    @Autowired UserRepository userRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired BankAccountRepository bankAccountRepository;
    @Autowired FinancialTransactionRepository transactionRepository;
    @Autowired LedgerEntryRepository ledgerEntryRepository;
    @Autowired AuditLogRepository auditLogRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired TransactionService transactionService;
    @Autowired LedgerService ledgerService;
    @Autowired PaymentService paymentService;

    private User officer;
    private Customer customer;
    private BankAccount source;
    private BankAccount target;

    @BeforeEach
    void setUp() {
        TestFixture.ensureLedger(ledgerAccountRepository);
        officer = TestFixture.user(userRepository, passwordEncoder, "invariant-officer", Role.FINANCIAL_OFFICER);
        customer = TestFixture.customer(customerRepository, officer, "INV");
        source = TestFixture.account(bankAccountRepository, customer, AccountType.SAVINGS, "1000000");
        target = TestFixture.account(bankAccountRepository, customer, AccountType.CURRENT, "1000000");
        authenticate(officer);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void idempotentReplayDoesNotCreateDuplicateTransactionOrLedgerPosting() {
        String key = "replay-" + UUID.randomUUID();
        long transactionsBefore = transactionRepository.count();
        long entriesBefore = ledgerEntryRepository.count();

        TransactionResponse first = transactionService.execute(TransactionType.DEPOSIT, null,
                source.getAccountNumber(), new BigDecimal("1000.00"), key, "Replay", "TEST", officer);
        TransactionResponse second = transactionService.execute(TransactionType.DEPOSIT, null,
                source.getAccountNumber(), new BigDecimal("1000.00"), key, "Replay", "TEST", officer);

        assertEquals(first.id(), second.id());
        assertEquals(first.reference(), second.reference());
        assertEquals(first.status(), second.status());
        assertEquals(first.createdAt(), second.createdAt());
        assertEquals(transactionsBefore + 1, transactionRepository.count());
        assertEquals(entriesBefore + 2, ledgerEntryRepository.count());
        assertEquals(2, ledgerEntryRepository.findByTransactionId(first.id()).size());
        assertEquals(0, reload(source).getBalance().compareTo(new BigDecimal("1000.00")));
    }

    @Test
    void idempotencyKeyReuseWithDifferentAmountIsRejectedWithoutSideEffects() {
        String key = "conflict-" + UUID.randomUUID();
        transactionService.execute(TransactionType.DEPOSIT, null, source.getAccountNumber(),
                new BigDecimal("500.00"), key, "First", "TEST", officer);
        long transactionsBefore = transactionRepository.count();
        long entriesBefore = ledgerEntryRepository.count();

        FinanceException exception = assertThrows(FinanceException.class, () ->
                transactionService.execute(TransactionType.DEPOSIT, null, source.getAccountNumber(),
                        new BigDecimal("600.00"), key, "Second", "TEST", officer));

        assertEquals(HttpStatus.CONFLICT, exception.status());
        assertEquals("CONFLICT", exception.code());
        assertTrue(exception.getMessage().contains("different request"));
        assertEquals(transactionsBefore, transactionRepository.count());
        assertEquals(entriesBefore, ledgerEntryRepository.count());
        assertEquals(0, reload(source).getBalance().compareTo(new BigDecimal("500.00")));
    }

    @Test
    void reversalCreatesCompensatingEntriesRestoresBalancesAndIsAudited() {
        transactionService.execute(TransactionType.DEPOSIT, null, source.getAccountNumber(),
                new BigDecimal("5000.00"), "fund-" + UUID.randomUUID(), "Funding", "TEST", officer);
        TransactionResponse transfer = transactionService.execute(TransactionType.TRANSFER,
                source.getAccountNumber(), target.getAccountNumber(), new BigDecimal("1200.00"),
                "transfer-" + UUID.randomUUID(), "Transfer", "TEST", officer);
        BigDecimal sourceBeforeReversal = reload(source).getBalance();
        BigDecimal targetBeforeReversal = reload(target).getBalance();
        List<LedgerEntry> originalEntries = ledgerEntryRepository.findByTransactionId(transfer.id());

        TransactionResponse reversal = transactionService.reverse(transfer.reference(), "Documented correction");

        assertEquals("POSTED", reversal.status());
        assertEquals(TransactionStatus.REVERSED, transactionRepository.findByReference(transfer.reference())
                .orElseThrow().getStatus());
        List<LedgerEntry> reversalEntries = ledgerEntryRepository.findByTransactionId(reversal.id());
        assertEquals(originalEntries.size(), reversalEntries.size());
        for (LedgerEntry original : originalEntries) {
            UUID accountId = original.getLedgerAccount().getId();
            EntryDirection opposite = original.getDirection() == EntryDirection.DEBIT
                    ? EntryDirection.CREDIT : EntryDirection.DEBIT;
            assertEquals(0, sum(originalEntries, accountId, original.getDirection())
                    .compareTo(sum(reversalEntries, accountId, opposite)));
        }
        assertEquals(0, reload(source).getBalance().compareTo(sourceBeforeReversal.add(new BigDecimal("1201.20"))));
        assertEquals(0, reload(target).getBalance().compareTo(targetBeforeReversal.subtract(new BigDecimal("1200.00"))));
        assertTrue(ledgerService.verifyTransaction(reversal.id()).balanced());
        assertTrue(auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc(
                        "FinancialTransaction", transfer.id().toString()).stream()
                .anyMatch(log -> log.getAction().equals("TRANSACTION_REVERSED")
                        && log.getDetails().contains(reversal.reference())
                        && log.getDetails().contains("Documented correction")
                        && officer.getUsername().equals(log.getActorUsername())));
    }

    @Test
    void reversingTwiceNeverPostsCompensatingEntriesTwice() {
        TransactionResponse deposit = transactionService.execute(TransactionType.DEPOSIT, null,
                source.getAccountNumber(), new BigDecimal("400.00"), "reverse-once-" + UUID.randomUUID(),
                "Reversible", "TEST", officer);
        TransactionResponse reversal = transactionService.reverse(deposit.reference(), "First reversal");
        long entriesAfterFirstReversal = ledgerEntryRepository.count();
        BigDecimal balanceAfterFirstReversal = reload(source).getBalance();

        TransactionResponse repeated = transactionService.reverse(deposit.reference(), "Duplicate reversal");

        assertEquals(reversal.id(), repeated.id());
        assertEquals(reversal.reference(), repeated.reference());
        assertEquals(reversal.status(), repeated.status());
        assertEquals(entriesAfterFirstReversal, ledgerEntryRepository.count());
        assertEquals(0, reload(source).getBalance().compareTo(balanceAfterFirstReversal));
        assertEquals(0, balanceAfterFirstReversal.compareTo(BigDecimal.ZERO.setScale(2)));
        assertEquals(2, ledgerEntryRepository.findByTransactionId(reversal.id()).size());
        assertEquals(reversal.reference(), transactionRepository.findByOriginalTransaction_Id(deposit.id())
                .orElseThrow().getReference());
    }

    @Test
    void clientIdempotencyKeyCollisionDoesNotHijackReversal() {
        String key = "collision-" + UUID.randomUUID();
        String collidingKey = "REV-" + key;
        TransactionResponse original = transactionService.execute(TransactionType.DEPOSIT, null,
                target.getAccountNumber(), new BigDecimal("500.00"), key, "Original", "TEST", officer);
        TransactionResponse clientTransaction = transactionService.execute(TransactionType.DEPOSIT, null,
                target.getAccountNumber(), new BigDecimal("100.00"), collidingKey, "Client collision", "TEST", officer);

        TransactionResponse reversal = transactionService.reverse(original.reference(), "Collision check");

        FinancialTransaction storedReversal = transactionRepository.findByOriginalTransaction_Id(original.id())
                .orElseThrow();
        assertNotEquals(clientTransaction.id(), storedReversal.getId());
        assertNotEquals(collidingKey, storedReversal.getIdempotencyKey());
        assertEquals(reversal.reference(), storedReversal.getReference());
        assertEquals(TransactionStatus.REVERSED, transactionRepository.findByReference(original.reference())
                .orElseThrow().getStatus());
        assertEquals(0, reload(target).getBalance().compareTo(new BigDecimal("100.00")));
    }

    @Test
    void inactiveAccountCannotBeReversed() {
        transactionService.execute(TransactionType.DEPOSIT, null, source.getAccountNumber(),
                new BigDecimal("1000.00"), "inactive-fund-" + UUID.randomUUID(), "Funding", "TEST", officer);
        TransactionResponse transfer = transactionService.execute(TransactionType.TRANSFER,
                source.getAccountNumber(), target.getAccountNumber(), new BigDecimal("300.00"),
                "inactive-transfer-" + UUID.randomUUID(), "Transfer", "TEST", officer);
        BankAccount frozenTarget = reload(target);
        frozenTarget.setStatus(AccountStatus.FROZEN);
        bankAccountRepository.save(frozenTarget);
        BigDecimal sourceBefore = reload(source).getBalance();
        BigDecimal targetBefore = reload(target).getBalance();
        long entriesBefore = ledgerEntryRepository.count();

        FinanceException exception = assertThrows(FinanceException.class, () ->
                transactionService.reverse(transfer.reference(), "Frozen target"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.status());
        assertTrue(exception.getMessage().contains("target account is not active"));
        assertEquals(TransactionStatus.POSTED, transactionRepository.findByReference(transfer.reference())
                .orElseThrow().getStatus());
        assertTrue(transactionRepository.findByOriginalTransaction_Id(transfer.id()).isEmpty());
        assertEquals(entriesBefore, ledgerEntryRepository.count());
        assertEquals(0, reload(source).getBalance().compareTo(sourceBefore));
        assertEquals(0, reload(target).getBalance().compareTo(targetBefore));
    }

    @Test
    void reversalThatWouldMakeBalanceNegativeIsRejected() {
        TransactionResponse deposit = transactionService.execute(TransactionType.DEPOSIT, null,
                target.getAccountNumber(), new BigDecimal("500.00"), "negative-fund-" + UUID.randomUUID(),
                "Funding", "TEST", officer);
        transactionService.execute(TransactionType.WITHDRAWAL, target.getAccountNumber(), null,
                new BigDecimal("450.00"), "negative-drain-" + UUID.randomUUID(), "Drain", "TEST", officer);
        BigDecimal balanceBefore = reload(target).getBalance();
        long entriesBefore = ledgerEntryRepository.count();

        FinanceException exception = assertThrows(FinanceException.class, () ->
                transactionService.reverse(deposit.reference(), "Overdraw reversal"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.status());
        assertTrue(exception.getMessage().contains("negative"));
        assertEquals(TransactionStatus.POSTED, transactionRepository.findByReference(deposit.reference())
                .orElseThrow().getStatus());
        assertTrue(transactionRepository.findByOriginalTransaction_Id(deposit.id()).isEmpty());
        assertEquals(entriesBefore, ledgerEntryRepository.count());
        assertEquals(0, reload(target).getBalance().compareTo(balanceBefore));
    }

    @Test
    void reversalAdjustmentsDoNotCountTowardOutgoingLimits() {
        BankAccount limited = TestFixture.account(bankAccountRepository, customer, AccountType.SAVINGS, "500.00");
        String prefix = UUID.randomUUID().toString();
        transactionService.execute(TransactionType.DEPOSIT, null, limited.getAccountNumber(),
                new BigDecimal("1000.00"), "limit-fund-" + prefix, "Funding", "TEST", officer);
        TransactionResponse outgoing = transactionService.execute(TransactionType.TRANSFER,
                limited.getAccountNumber(), target.getAccountNumber(), new BigDecimal("400.00"),
                "limit-out-" + prefix, "Transfer", "TEST", officer);
        TransactionResponse reversal = transactionService.reverse(outgoing.reference(), "Limit check");
        FinancialTransaction storedReversal = transactionRepository.findByReference(reversal.reference()).orElseThrow();
        Instant startOfDay = LocalDate.now(ZoneOffset.UTC).atStartOfDay(ZoneOffset.UTC).toInstant();

        assertEquals(TransactionType.ADJUSTMENT, storedReversal.getType());
        assertEquals(TransactionStatus.POSTED, storedReversal.getStatus());
        assertEquals(limited.getAccountNumber(), reversal.sourceAccountNumber());
        assertEquals(0, transactionRepository.outgoingSince(limited.getId(), startOfDay)
                .compareTo(BigDecimal.ZERO));
        TransactionResponse next = transactionService.execute(TransactionType.TRANSFER,
                limited.getAccountNumber(), target.getAccountNumber(), new BigDecimal("100.00"),
                "limit-next-" + prefix, "Transfer", "TEST", officer);

        assertEquals("POSTED", next.status());
        assertNotEquals(reversal.id(), next.id());
    }

    @Test
    void nonPositiveAmountsAreRejectedWithoutPosting() {
        long transactionsBefore = transactionRepository.count();
        long entriesBefore = ledgerEntryRepository.count();

        for (BigDecimal amount : List.of(BigDecimal.ZERO, new BigDecimal("-1.00"))) {
            FinanceException exception = assertThrows(FinanceException.class, () ->
                    transactionService.execute(TransactionType.DEPOSIT, null, source.getAccountNumber(),
                            amount, "amount-" + amount + "-" + UUID.randomUUID(), "Invalid", "TEST", officer));
            assertEquals(HttpStatus.BAD_REQUEST, exception.status());
            assertTrue(exception.getMessage().contains("greater than zero"));
        }

        assertEquals(transactionsBefore, transactionRepository.count());
        assertEquals(entriesBefore, ledgerEntryRepository.count());
    }

    @Test
    void inactiveAccountsCannotSendOrReceiveFunds() {
        source.setStatus(AccountStatus.FROZEN);
        bankAccountRepository.save(source);
        target.setStatus(AccountStatus.CLOSED);
        bankAccountRepository.save(target);
        long transactionsBefore = transactionRepository.count();
        long entriesBefore = ledgerEntryRepository.count();

        FinanceException withdrawal = assertThrows(FinanceException.class, () ->
                transactionService.execute(TransactionType.WITHDRAWAL, source.getAccountNumber(), null,
                        new BigDecimal("100.00"), "frozen-" + UUID.randomUUID(), "Invalid", "TEST", officer));
        FinanceException deposit = assertThrows(FinanceException.class, () ->
                transactionService.execute(TransactionType.DEPOSIT, null, target.getAccountNumber(),
                        new BigDecimal("100.00"), "closed-" + UUID.randomUUID(), "Invalid", "TEST", officer));

        assertTrue(withdrawal.getMessage().contains("source account is not active"));
        assertTrue(deposit.getMessage().contains("target account is not active"));
        assertEquals(transactionsBefore, transactionRepository.count());
        assertEquals(entriesBefore, ledgerEntryRepository.count());
    }

    @Test
    void trialBalanceNetsToZeroAfterMixedOperationsAndReversal() {
        String prefix = UUID.randomUUID().toString();
        TransactionResponse deposit = transactionService.execute(TransactionType.DEPOSIT, null,
                source.getAccountNumber(), new BigDecimal("1000.00"), "tb-dep-" + prefix, "Deposit", "TEST", officer);
        TransactionResponse withdrawal = transactionService.execute(TransactionType.WITHDRAWAL,
                source.getAccountNumber(), null, new BigDecimal("100.00"), "tb-wd-" + prefix, "Cash", "TEST", officer);
        TransactionResponse transfer = transactionService.execute(TransactionType.TRANSFER,
                source.getAccountNumber(), target.getAccountNumber(), new BigDecimal("200.00"),
                "tb-trf-" + prefix, "Transfer", "TEST", officer);
        TransactionResponse payment = transactionService.execute(TransactionType.PAYMENT,
                source.getAccountNumber(), target.getAccountNumber(), new BigDecimal("150.00"),
                "tb-pay-" + prefix, "Payment", "TEST", officer);
        TransactionResponse reversal = transactionService.reverse(payment.reference(), "Trial balance correction");

        for (TransactionResponse response : List.of(deposit, withdrawal, transfer, payment, reversal)) {
            assertTrue(ledgerService.verifyTransaction(response.id()).balanced());
        }
        Map<String, Map<String, Object>> report = ledgerService.trialBalanceReport();
        BigDecimal trialBalanceNet = report.values().stream()
                .map(values -> (BigDecimal) values.get("net"))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, trialBalanceNet.compareTo(BigDecimal.ZERO));
        BigDecimal allDebits = ledgerEntryRepository.sumByDirection(EntryDirection.DEBIT,
                Instant.now().minus(1, ChronoUnit.DAYS), Instant.now().plus(1, ChronoUnit.DAYS));
        BigDecimal allCredits = ledgerEntryRepository.sumByDirection(EntryDirection.CREDIT,
                Instant.now().minus(1, ChronoUnit.DAYS), Instant.now().plus(1, ChronoUnit.DAYS));
        assertEquals(0, allDebits.compareTo(allCredits));
    }

    private BigDecimal sum(List<LedgerEntry> entries, UUID accountId, EntryDirection direction) {
        return entries.stream()
                .filter(entry -> entry.getLedgerAccount().getId().equals(accountId) && entry.getDirection() == direction)
                .map(LedgerEntry::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BankAccount reload(BankAccount account) {
        return bankAccountRepository.findById(account.getId()).orElseThrow();
    }

    private void authenticate(User user) {
        AuthenticatedUser principal = new AuthenticatedUser(user.getId(), user.getUsername(),
                user.getPasswordHash(), user.getRole(), user.isEnabled(), user.isLocked());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                principal, null, principal.getAuthorities()));
    }
}
