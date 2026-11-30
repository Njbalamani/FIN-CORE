package com.fincore;

import com.fincore.domain.*;
import com.fincore.repository.*;
import com.fincore.service.LedgerService;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class TestFixture {
    private TestFixture() {
    }

    public static void ensureLedger(LedgerAccountRepository repository) {
        create(repository, LedgerService.CASH_CODE, LedgerAccountType.ASSET, EntryDirection.DEBIT);
        create(repository, "GL-CUSTOMER-LIABILITIES", LedgerAccountType.LIABILITY, EntryDirection.CREDIT);
        create(repository, LedgerService.FEES_CODE, LedgerAccountType.INCOME, EntryDirection.CREDIT);
        create(repository, LedgerService.ADJUSTMENT_CODE, LedgerAccountType.EXPENSE, EntryDirection.DEBIT);
    }

    private static void create(LedgerAccountRepository repository, String code, LedgerAccountType type,
                               EntryDirection direction) {
        if (repository.findByCode(code).isEmpty()) {
            repository.save(LedgerAccount.builder().code(code).name(code).type(type)
                    .normalBalance(direction).currency("USD").active(true).description("test").build());
        }
    }

    public static User user(UserRepository repository, PasswordEncoder encoder, String prefix, Role role) {
        String username = prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
        return repository.save(User.builder()
                .username(username)
                .email(username + "@test.local")
                .passwordHash(encoder.encode("Test@12345"))
                .fullName("Test " + role)
                .role(role)
                .enabled(true)
                .locked(false)
                .mfaEnabled(false)
                .failedLoginAttempts(0)
                .build());
    }

    public static Customer customer(CustomerRepository repository, User user, String prefix) {
        String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return repository.save(Customer.builder()
                .customerCode(prefix + suffix)
                .user(user)
                .firstName("Test")
                .lastName("Customer")
                .email(user.getEmail())
                .phone("+10000000000")
                .city("Test City")
                .country("United States")
                .kycStatus(KycStatus.VERIFIED)
                .verificationStatus(KycStatus.VERIFIED)
                .riskTier("STANDARD")
                .verifiedAt(Instant.now())
                .build());
    }

    public static BankAccount account(BankAccountRepository repository, Customer customer, AccountType type,
                                      String dailyLimit) {
        return repository.save(BankAccount.builder()
                .accountNumber("T" + UUID.randomUUID().toString().replace("-", "").substring(0, 11).toUpperCase())
                .accountType(type)
                .customer(customer)
                .currency("USD")
                .balance(BigDecimal.ZERO.setScale(2))
                .availableBalance(BigDecimal.ZERO.setScale(2))
                .status(AccountStatus.ACTIVE)
                .dailyLimit(new BigDecimal(dailyLimit))
                .monthlyLimit(new BigDecimal("1000000.00"))
                .branchCode("TEST")
                .openedAt(Instant.now())
                .build());
    }
}
