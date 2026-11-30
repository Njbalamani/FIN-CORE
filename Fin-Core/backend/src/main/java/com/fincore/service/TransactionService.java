package com.fincore.service;

import com.fincore.domain.*;
import com.fincore.dto.TransactionResponse;
import com.fincore.repository.BankAccountRepository;
import com.fincore.repository.CustomerRepository;
import com.fincore.repository.FinancialTransactionRepository;
import com.fincore.repository.TransactionReferenceRepository;
import com.fincore.repository.UserRepository;
import com.fincore.web.FinanceException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TransactionService {
    private final FinancialTransactionRepository transactionRepository;
    private final BankAccountRepository bankAccountRepository;
    private final TransactionReferenceRepository referenceRepository;
    private final LedgerService ledgerService;
    private final RiskEngine riskEngine;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final ReferenceGenerator referenceGenerator;
    private final UserRepository userRepository;
    private final CustomerRepository customerRepository;

    @Transactional
    public TransactionResponse deposit(String accountNumber, BigDecimal amount, String idempotencyKey,
                                       String description, String category) {
        return execute(TransactionType.DEPOSIT, null, accountNumber, amount, idempotencyKey,
                description, category, currentUser());
    }

    @Transactional
    public TransactionResponse withdraw(String accountNumber, BigDecimal amount, String idempotencyKey,
                                        String description, String category) {
        return execute(TransactionType.WITHDRAWAL, accountNumber, null, amount, idempotencyKey,
                description, category, currentUser());
    }

    @Transactional
    public TransactionResponse transfer(String sourceAccountNumber, String targetAccountNumber, BigDecimal amount,
                                        String idempotencyKey, String description, String category) {
        return execute(TransactionType.TRANSFER, sourceAccountNumber, targetAccountNumber, amount, idempotencyKey,
                description, category, currentUser());
    }

    @Transactional
    public TransactionResponse execute(TransactionType type, String sourceNumber, String targetNumber,
                                       BigDecimal amount, String idempotencyKey, String description,
                                       String category, User initiator) {
        BigDecimal principal = MoneyUtil.money(amount);
        if (!MoneyUtil.isPositive(principal)) {
            throw FinanceException.badRequest("Amount must be greater than zero");
        }
        String key = idempotencyKey == null ? "" : idempotencyKey.trim();
        if (key.isEmpty()) {
            throw FinanceException.badRequest("Idempotency key is required");
        }

        BankAccount[] accounts = lockAccounts(sourceNumber, targetNumber);
        BankAccount source = accounts[0];
        BankAccount target = accounts[1];
        authorizeCustomerAccounts(initiator, source, target);

        var existing = transactionRepository.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            validateSameRequest(existing.get(), type, sourceNumber, targetNumber, principal);
            return toResponse(existing.get());
        }

        if (type == TransactionType.DEPOSIT && target == null) {
            throw FinanceException.badRequest("Deposit requires a target account");
        }
        if (type == TransactionType.WITHDRAWAL && source == null) {
            throw FinanceException.badRequest("Withdrawal requires a source account");
        }
        if ((type == TransactionType.TRANSFER || type == TransactionType.PAYMENT)
                && (source == null || target == null || source.getId().equals(target.getId()))) {
            throw FinanceException.badRequest("Transfer requires two different accounts");
        }

        validateAccount(source, "source");
        validateAccount(target, "target");
        if (source != null && target != null && !source.getCurrency().equals(target.getCurrency())) {
            throw FinanceException.badRequest("Currency mismatch between accounts");
        }

        BigDecimal fee = calculateFee(type, principal);
        if (source != null) {
            validateLimits(source, principal);
            BigDecimal outgoing = source.getBalance().subtract(principal).subtract(fee);
            if (outgoing.compareTo(BigDecimal.ZERO) < 0) {
                throw FinanceException.badRequest("Insufficient funds in account " + source.getAccountNumber());
            }
        }

        String reference = referenceGenerator.next("TX");
        FinancialTransaction transaction = transactionRepository.save(FinancialTransaction.builder()
                .reference(reference)
                .idempotencyKey(key)
                .sourceAccount(source)
                .targetAccount(target)
                .type(type)
                .status(TransactionStatus.PENDING)
                .amount(principal)
                .fee(fee)
                .currency(source != null ? source.getCurrency() : target.getCurrency())
                .description(description)
                .category(category)
                .initiatedBy(initiator)
                .build());
        referenceRepository.save(com.fincore.domain.TransactionReference.builder()
                .reference(reference)
                .entityType("FinancialTransaction")
                .entityId(transaction.getId())
                .build());

        ledgerService.post(transaction, principal, fee);
        applyBalanceChanges(type, source, target, principal, fee);
        transaction.setStatus(TransactionStatus.POSTED);
        transaction.setPostedAt(Instant.now());
        transactionRepository.save(transaction);

        auditService.record("TRANSACTION_POSTED", "FinancialTransaction", transaction.getId().toString(),
                type + " " + principal + " " + transaction.getCurrency() + " ref=" + reference);
        notificationService.notifyTransaction(transaction);
        riskEngine.evaluate(transaction);
        return toResponse(transaction);
    }

    @Transactional
    public TransactionResponse reverse(String reference, String reason) {
        FinancialTransaction original = transactionRepository.findByReference(reference)
                .orElseThrow(() -> FinanceException.notFound("Transaction not found: " + reference));
        String sourceNumber = original.getSourceAccount() == null ? null : original.getSourceAccount().getAccountNumber();
        String targetNumber = original.getTargetAccount() == null ? null : original.getTargetAccount().getAccountNumber();
        BankAccount[] accounts = lockAccounts(sourceNumber, targetNumber);
        BankAccount source = accounts[0];
        BankAccount target = accounts[1];
        User initiator = currentUserOrSystem();
        authorizeCustomerAccounts(initiator, source, target);

        var existing = transactionRepository.findByOriginalTransaction_Id(original.getId());
        if (existing.isPresent()) {
            return toResponse(existing.get());
        }
        if (original.getStatus() != TransactionStatus.POSTED) {
            throw FinanceException.badRequest("Only posted transactions can be reversed");
        }
        validateAccount(source, "source");
        validateAccount(target, "target");
        validateReversalBalances(original.getType(), source, target, original.getAmount(), original.getFee());

        FinancialTransaction reversal = transactionRepository.save(FinancialTransaction.builder()
                .reference(referenceGenerator.next("RV"))
                .idempotencyKey("REV-" + UUID.randomUUID())
                .originalTransaction(original)
                .sourceAccount(source)
                .targetAccount(target)
                .type(TransactionType.ADJUSTMENT)
                .status(TransactionStatus.PENDING)
                .amount(original.getAmount())
                .fee(original.getFee())
                .currency(original.getCurrency())
                .description("Reversal of " + reference + ": " + reason)
                .category("REVERSAL")
                .initiatedBy(initiator)
                .build());
        ledgerService.postReversal(original, reversal);
        reverseBalanceChanges(original.getType(), source, target, original.getAmount(), original.getFee());
        reversal.setStatus(TransactionStatus.POSTED);
        reversal.setPostedAt(Instant.now());
        original.setStatus(TransactionStatus.REVERSED);
        transactionRepository.save(reversal);
        transactionRepository.save(original);
        auditService.record("TRANSACTION_REVERSED", "FinancialTransaction", original.getId().toString(),
                "Reversal " + reversal.getReference() + ", reason=" + reason);
        notificationService.notifyTransaction(reversal);
        return toResponse(reversal);
    }

    @Transactional(readOnly = true)
    public List<TransactionResponse> statement(String accountNumber, Instant from, Instant to) {
        BankAccount account = bankAccountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> FinanceException.notFound("Account not found"));
        return transactionRepository.findStatement(account.getId(), from, to).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public TransactionResponse get(String reference) {
        FinancialTransaction transaction = transactionRepository.findByReference(reference)
                .orElseThrow(() -> FinanceException.notFound("Transaction not found"));
        if (isCustomerRole() && !isOwnedBy(transaction, currentUser().getId())) {
            throw FinanceException.forbidden("Customers may only view their own transactions");
        }
        return toResponse(transaction);
    }

    @Transactional(readOnly = true)
    public List<TransactionResponse> recent() {
        if (isCustomerRole()) {
            return transactionRepository.findRecentByCustomerUserId(currentUser().getId(), PageRequest.of(0, 50))
                    .stream().map(this::toResponse).toList();
        }
        return transactionRepository.findTop50ByOrderByCreatedAtDesc().stream().map(this::toResponse).toList();
    }

    private BankAccount lockAccount(String accountNumber) {
        return bankAccountRepository.findByAccountNumberForUpdate(accountNumber)
                .orElseThrow(() -> FinanceException.notFound("Account not found: " + accountNumber));
    }

    private BankAccount[] lockAccounts(String sourceNumber, String targetNumber) {
        if (sourceNumber == null && targetNumber == null) {
            return new BankAccount[]{null, null};
        }
        if (sourceNumber == null) {
            return new BankAccount[]{null, lockAccount(targetNumber)};
        }
        if (targetNumber == null) {
            return new BankAccount[]{lockAccount(sourceNumber), null};
        }
        if (sourceNumber.equals(targetNumber)) {
            BankAccount account = lockAccount(sourceNumber);
            return new BankAccount[]{account, account};
        }
        String firstNumber = sourceNumber.compareTo(targetNumber) <= 0 ? sourceNumber : targetNumber;
        BankAccount first = lockAccount(firstNumber);
        BankAccount second = lockAccount(firstNumber.equals(sourceNumber) ? targetNumber : sourceNumber);
        return firstNumber.equals(sourceNumber) ? new BankAccount[]{first, second} : new BankAccount[]{second, first};
    }

    private boolean isCustomerRole() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals(Role.CUSTOMER.authority()));
    }

    private boolean isOwnedBy(FinancialTransaction transaction, UUID userId) {
        return ownsAccount(transaction.getSourceAccount(), userId) || ownsAccount(transaction.getTargetAccount(), userId);
    }

    private boolean ownsAccount(BankAccount account, UUID userId) {
        return account != null && account.getCustomer() != null && account.getCustomer().getUser() != null
                && account.getCustomer().getUser().getId().equals(userId);
    }

    private void authorizeCustomerAccounts(User initiator, BankAccount source, BankAccount target) {
        if (initiator == null || initiator.getRole() != Role.CUSTOMER) {
            return;
        }
        Customer customer = customerRepository.findByUserId(initiator.getId())
                .orElseThrow(() -> FinanceException.forbidden("Customer profile required for money movement"));
        if (customer.getKycStatus() != KycStatus.VERIFIED) {
            throw FinanceException.forbidden("KYC verification required for money movement");
        }
        if (source != null && (source.getCustomer() == null
                || !source.getCustomer().getId().equals(customer.getId()))) {
            throw FinanceException.forbidden("Customer does not own the source account");
        }
        if (target != null && (target.getCustomer() == null
                || !target.getCustomer().getId().equals(customer.getId()))) {
            throw FinanceException.forbidden("Customer does not own the target account");
        }
    }

    private void validateAccount(BankAccount account, String label) {
        if (account != null && account.getStatus() != AccountStatus.ACTIVE) {
            throw FinanceException.badRequest(label + " account is not active");
        }
    }

    private void validateLimits(BankAccount account, BigDecimal principal) {
        Instant startOfDay = LocalDate.now(ZoneOffset.UTC).atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant startOfMonth = LocalDate.now(ZoneOffset.UTC).withDayOfMonth(1)
                .atStartOfDay(ZoneOffset.UTC).toInstant();
        BigDecimal daily = transactionRepository.outgoingSince(account.getId(), startOfDay).add(principal);
        BigDecimal monthly = transactionRepository.outgoingSince(account.getId(), startOfMonth).add(principal);
        if (daily.compareTo(account.getDailyLimit()) > 0) {
            throw FinanceException.badRequest("Daily transaction limit exceeded for " + account.getAccountNumber());
        }
        if (monthly.compareTo(account.getMonthlyLimit()) > 0) {
            throw FinanceException.badRequest("Monthly transaction limit exceeded for " + account.getAccountNumber());
        }
    }

    private void validateReversalBalances(TransactionType type, BankAccount source, BankAccount target,
                                          BigDecimal principal, BigDecimal fee) {
        if (type == TransactionType.DEPOSIT) {
            if (target != null) {
                BigDecimal net = MoneyUtil.money(principal.subtract(fee));
                ensureNonNegative(target, target.getBalance().subtract(net));
                ensureNonNegative(target, target.getAvailableBalance().subtract(net));
            }
            return;
        }
        if (target != null) {
            ensureNonNegative(target, target.getBalance().subtract(principal));
            ensureNonNegative(target, target.getAvailableBalance().subtract(principal));
        }
    }

    private void ensureNonNegative(BankAccount account, BigDecimal resultingBalance) {
        if (resultingBalance.compareTo(BigDecimal.ZERO) < 0) {
            throw FinanceException.badRequest("Reversal would make account balance negative: "
                    + account.getAccountNumber());
        }
    }

    private BigDecimal calculateFee(TransactionType type, BigDecimal principal) {
        BigDecimal rate = switch (type) {
            case TRANSFER, PAYMENT -> new BigDecimal("0.001");
            case WITHDRAWAL -> new BigDecimal("0.0005");
            default -> BigDecimal.ZERO;
        };
        return principal.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    private void applyBalanceChanges(TransactionType type, BankAccount source, BankAccount target,
                                     BigDecimal principal, BigDecimal fee) {
        if (type == TransactionType.DEPOSIT) {
            target.setBalance(MoneyUtil.money(target.getBalance().add(principal)));
            target.setAvailableBalance(MoneyUtil.money(target.getAvailableBalance().add(principal)));
            bankAccountRepository.save(target);
            return;
        }
        if (source == null) {
            return;
        }
        source.setBalance(MoneyUtil.money(source.getBalance().subtract(principal).subtract(fee)));
        source.setAvailableBalance(MoneyUtil.money(source.getAvailableBalance().subtract(principal).subtract(fee)));
        bankAccountRepository.save(source);
        if (target != null) {
            target.setBalance(MoneyUtil.money(target.getBalance().add(principal)));
            target.setAvailableBalance(MoneyUtil.money(target.getAvailableBalance().add(principal)));
            bankAccountRepository.save(target);
        }
    }

    private void reverseBalanceChanges(TransactionType type, BankAccount source, BankAccount target,
                                       BigDecimal principal, BigDecimal fee) {
        if (type == TransactionType.DEPOSIT) {
            if (target != null) {
                BigDecimal net = MoneyUtil.money(principal.subtract(fee));
                target.setBalance(MoneyUtil.money(target.getBalance().subtract(net)));
                target.setAvailableBalance(MoneyUtil.money(target.getAvailableBalance().subtract(net)));
                bankAccountRepository.save(target);
            }
            return;
        }
        if (source != null) {
            BigDecimal net = MoneyUtil.money(principal.add(fee));
            source.setBalance(MoneyUtil.money(source.getBalance().add(net)));
            source.setAvailableBalance(MoneyUtil.money(source.getAvailableBalance().add(net)));
            bankAccountRepository.save(source);
        }
        if (target != null) {
            target.setBalance(MoneyUtil.money(target.getBalance().subtract(principal)));
            target.setAvailableBalance(MoneyUtil.money(target.getAvailableBalance().subtract(principal)));
            bankAccountRepository.save(target);
        }
    }

    private void validateSameRequest(FinancialTransaction transaction, TransactionType type, String sourceNumber,
                                     String targetNumber, BigDecimal principal) {
        String existingSource = transaction.getSourceAccount() == null ? null
                : transaction.getSourceAccount().getAccountNumber();
        String existingTarget = transaction.getTargetAccount() == null ? null
                : transaction.getTargetAccount().getAccountNumber();
        if (transaction.getType() != type || transaction.getAmount().compareTo(principal) != 0
                || !java.util.Objects.equals(existingSource, sourceNumber)
                || !java.util.Objects.equals(existingTarget, targetNumber)) {
            throw FinanceException.conflict("Idempotency key was already used for a different request");
        }
    }

    private User currentUser() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
            throw FinanceException.forbidden("Authenticated user required");
        }
        return userRepository.findByUsername(authentication.getName())
                .orElseThrow(() -> FinanceException.notFound("Authenticated user not found in database"));
    }

    private User currentUserOrSystem() {
        try {
            return currentUser();
        } catch (FinanceException exception) {
            return userRepository.findByUsername("sysadmin").orElse(null);
        }
    }

    private TransactionResponse toResponse(FinancialTransaction transaction) {
        return new TransactionResponse(transaction.getId(), transaction.getReference(), transaction.getType().name(),
                transaction.getStatus().name(), transaction.getAmount(), transaction.getFee(), transaction.getCurrency(),
                transaction.getDescription(),
                transaction.getSourceAccount() == null ? null : transaction.getSourceAccount().getAccountNumber(),
                transaction.getTargetAccount() == null ? null : transaction.getTargetAccount().getAccountNumber(),
                transaction.getCreatedAt(), transaction.getPostedAt(), transaction.getFailureReason());
    }
}
