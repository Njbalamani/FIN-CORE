package com.fincore.config;

import com.fincore.domain.*;
import com.fincore.dto.PaymentRequest;
import com.fincore.dto.ReconciliationRequest;
import com.fincore.repository.*;
import com.fincore.security.AuthenticatedUser;
import com.fincore.service.*;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Component
@RequiredArgsConstructor
public class DemoDataInitializer implements CommandLineRunner {
    private static final Logger log = LoggerFactory.getLogger(DemoDataInitializer.class);
    private static final String DEMO_PASSWORD = "Demo@12345";

    private final UserRepository userRepository;
    private final CustomerRepository customerRepository;
    private final BankAccountRepository accountRepository;
    private final LedgerAccountRepository ledgerAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final CustomerService customerService;
    private final AccountService accountService;
    private final TransactionService transactionService;
    private final PaymentService paymentService;
    private final ReconciliationService reconciliationService;
    private final ReferenceGenerator referenceGenerator;

    @Value("${fincore.demo.enabled:false}")
    private boolean demoEnabled;

    @Override
    public void run(String... args) {
        if (!demoEnabled) {
            return;
        }
        ensureLedgerAccounts();
        User admin = user("sysadmin", "admin@fincore.local", Role.SUPER_ADMIN, "System Administrator");
        user("bankadmin", "bankadmin@fincore.local", Role.BANK_ADMIN, "Bank Administrator");
        user("branchmanager", "manager@fincore.local", Role.BRANCH_MANAGER, "Branch Manager");
        user("officer", "officer@fincore.local", Role.FINANCIAL_OFFICER, "Financial Officer");
        user("auditor", "auditor@fincore.local", Role.AUDITOR, "Auditor");

        Customer alice = customer(user("alice", "alice@example.local", Role.CUSTOMER, "Alice Morgan"),
                "Alice", "Morgan");
        Customer bob = customer(user("bob", "bob@example.local", Role.CUSTOMER, "Bob Chen"),
                "Bob", "Chen");

        var aliceSavings = account(alice, AccountType.SAVINGS, "BR001");
        var aliceCurrent = account(alice, AccountType.CURRENT, "BR001");
        var aliceBusiness = account(alice, AccountType.BUSINESS, "BR002");
        var bobSavings = account(bob, AccountType.SAVINGS, "BR001");

        AuthenticatedUser principal = new AuthenticatedUser(admin.getId(), admin.getUsername(),
                admin.getPasswordHash(), admin.getRole(), true, false);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                principal, null, principal.getAuthorities()));
        try {
            transactionService.deposit(aliceSavings.getAccountNumber(), new BigDecimal("25000.00"),
                    "DEMO-DEP-ALICE-1", "Synthetic salary deposit", "DEPOSIT");
            transactionService.deposit(bobSavings.getAccountNumber(), new BigDecimal("12000.00"),
                    "DEMO-DEP-BOB-1", "Synthetic deposit", "DEPOSIT");
            transactionService.deposit(aliceCurrent.getAccountNumber(), new BigDecimal("8000.00"),
                    "DEMO-DEP-CURRENT", "Synthetic current account funding", "DEPOSIT");
            transactionService.deposit(aliceBusiness.getAccountNumber(), new BigDecimal("40000.00"),
                    "DEMO-DEP-BUSINESS", "Synthetic business funding", "DEPOSIT");
            transactionService.transfer(aliceSavings.getAccountNumber(), bobSavings.getAccountNumber(),
                    new BigDecimal("3500.00"), "DEMO-TRF-1", "Synthetic rent payment", "TRANSFER");
            transactionService.withdraw(bobSavings.getAccountNumber(), new BigDecimal("1200.00"),
                    "DEMO-WITH-1", "Synthetic cash withdrawal", "WITHDRAWAL");
            transactionService.transfer(aliceBusiness.getAccountNumber(), bobSavings.getAccountNumber(),
                    new BigDecimal("26000.00"), "DEMO-TRF-HIGH", "Synthetic large vendor transfer", "BUSINESS");
            paymentService.initiate(new PaymentRequest("DEMO-PAY-1", aliceCurrent.getAccountNumber(),
                    bobSavings.getAccountNumber(), new BigDecimal("2500.00"), PaymentMethod.BANK_TRANSFER,
                    "Synthetic sandbox payment"));
            reconciliationService.run(new ReconciliationRequest(Instant.now().minus(30, ChronoUnit.DAYS),
                    Instant.now().plus(1, ChronoUnit.DAYS), "Synthetic demonstration period"));
        } finally {
            SecurityContextHolder.clearContext();
        }

        log.info("FinCore synthetic demo data ready. Accounts: {}", List.of(
                aliceSavings.getAccountNumber(), aliceCurrent.getAccountNumber(),
                aliceBusiness.getAccountNumber(), bobSavings.getAccountNumber()).toString());
        log.info("Demo login credentials: sysadmin/{} (also alice, bob, officer, auditor) - SANDBOX ONLY",
                DEMO_PASSWORD);
    }

    private void ensureLedgerAccounts() {
        createLedger(LedgerService.CASH_CODE, "Cash and Cash Equivalents (USD)",
                LedgerAccountType.ASSET, EntryDirection.DEBIT);
        createLedger("GL-CUSTOMER-LIABILITIES", "Customer Deposits Liability",
                LedgerAccountType.LIABILITY, EntryDirection.CREDIT);
        createLedger(LedgerService.FEES_CODE, "Fee Income",
                LedgerAccountType.INCOME, EntryDirection.CREDIT);
        createLedger(LedgerService.ADJUSTMENT_CODE, "Reconciliation Adjustments",
                LedgerAccountType.EXPENSE, EntryDirection.DEBIT);
    }

    private void createLedger(String code, String name, LedgerAccountType type, EntryDirection normalBalance) {
        if (ledgerAccountRepository.findByCode(code).isEmpty()) {
            ledgerAccountRepository.save(LedgerAccount.builder()
                    .code(code)
                    .name(name)
                    .type(type)
                    .normalBalance(normalBalance)
                    .currency("USD")
                    .active(true)
                    .description("Sandbox general ledger account")
                    .build());
        }
    }

    private User user(String username, String email, Role role, String fullName) {
        return userRepository.findByUsername(username).orElseGet(() -> userRepository.save(User.builder()
                .username(username)
                .email(email)
                .passwordHash(passwordEncoder.encode(DEMO_PASSWORD))
                .fullName(fullName)
                .role(role)
                .enabled(true)
                .locked(false)
                .mfaEnabled(false)
                .failedLoginAttempts(0)
                .build()));
    }

    private Customer customer(User user, String firstName, String lastName) {
        return customerRepository.findByUserId(user.getId()).orElseGet(() ->
                customerRepository.save(Customer.builder()
                        .customerCode(referenceGenerator.customerNumber())
                        .user(user)
                        .firstName(firstName)
                        .lastName(lastName)
                        .email(user.getEmail())
                        .phone("+10000000000")
                        .city("Sandbox City")
                        .country("United States")
                        .kycStatus(KycStatus.VERIFIED)
                        .verificationStatus(KycStatus.VERIFIED)
                        .riskTier("STANDARD")
                        .verifiedAt(Instant.now())
                        .build()));
    }

    private BankAccount account(Customer customer, AccountType type, String branch) {
        return accountRepository.findByCustomerIdOrderByCreatedAtDesc(customer.getId()).stream()
                .filter(account -> account.getAccountType() == type).findFirst()
                .orElseGet(() -> accountRepository.save(BankAccount.builder()
                        .accountNumber(referenceGenerator.accountNumber())
                        .accountType(type)
                        .customer(customer)
                        .currency("USD")
                        .balance(BigDecimal.ZERO.setScale(2))
                        .availableBalance(BigDecimal.ZERO.setScale(2))
                        .status(AccountStatus.ACTIVE)
                        .dailyLimit(new BigDecimal("100000.00"))
                        .monthlyLimit(new BigDecimal("500000.00"))
                        .branchCode(branch)
                        .openedAt(Instant.now())
                        .build()));
    }
}
