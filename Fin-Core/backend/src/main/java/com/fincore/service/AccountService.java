package com.fincore.service;

import com.fincore.domain.*;
import com.fincore.dto.AccountResponse;
import com.fincore.dto.CreateAccountRequest;
import com.fincore.dto.TransactionResponse;
import com.fincore.repository.BankAccountRepository;
import com.fincore.repository.CustomerRepository;
import com.fincore.repository.UserRepository;
import com.fincore.web.FinanceException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AccountService {
    private final BankAccountRepository accountRepository;
    private final CustomerRepository customerRepository;
    private final UserRepository userRepository;
    private final LedgerService ledgerService;
    private final ReferenceGenerator referenceGenerator;
    private final TransactionService transactionService;
    private final AuditService auditService;

    @Transactional
    public AccountResponse create(CreateAccountRequest request) {
        Customer customer = customerRepository.findById(request.customerId())
                .orElseThrow(() -> FinanceException.notFound("Customer not found"));
        BankAccount account = accountRepository.save(BankAccount.builder()
                .accountNumber(referenceGenerator.accountNumber())
                .accountType(request.accountType())
                .customer(customer)
                .currency("USD")
                .balance(BigDecimal.ZERO.setScale(2))
                .availableBalance(BigDecimal.ZERO.setScale(2))
                .status(AccountStatus.ACTIVE)
                .dailyLimit(MoneyUtil.money(request.dailyLimit()))
                .monthlyLimit(MoneyUtil.money(request.monthlyLimit()))
                .branchCode(request.branchCode())
                .openedAt(Instant.now())
                .build());
        ledgerService.customerAccount(account);
        auditService.record("ACCOUNT_CREATED", "BankAccount", account.getId().toString(),
                account.getAccountNumber() + " type=" + account.getAccountType());
        return toResponse(account);
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> list() {
        if (isCustomerRole()) {
            var customer = customerRepository.findByUserId(currentUserId())
                    .orElseThrow(() -> FinanceException.notFound("Customer profile not found"));
            return accountRepository.findByCustomerIdOrderByCreatedAtDesc(customer.getId())
                    .stream().map(this::toResponse).toList();
        }
        return accountRepository.findAll().stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public AccountResponse get(String accountNumber) {
        return toResponse(require(accountNumber));
    }

    @Transactional
    public AccountResponse changeStatus(String accountNumber, AccountStatus status) {
        BankAccount account = require(accountNumber);
        account.setStatus(status);
        if (status == AccountStatus.CLOSED) {
            account.setClosedAt(Instant.now());
        }
        BankAccount saved = accountRepository.save(account);
        auditService.record("ACCOUNT_STATUS_CHANGED", "BankAccount", account.getId().toString(),
                accountNumber + " -> " + status);
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<TransactionResponse> statement(String accountNumber, Instant from, Instant to) {
        require(accountNumber);
        return transactionService.statement(accountNumber, from, to);
    }

    private BankAccount require(String accountNumber) {
        BankAccount account = accountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> FinanceException.notFound("Account not found"));
        if (isCustomerRole() && (account.getCustomer().getUser() == null
                || !account.getCustomer().getUser().getId().equals(currentUserId()))) {
            throw FinanceException.forbidden("Customers may only view their own accounts");
        }
        return account;
    }

    private boolean isCustomerRole() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals(Role.CUSTOMER.authority()));
    }

    private UUID currentUserId() {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByUsername(username)
                .orElseThrow(() -> FinanceException.notFound("User not found"))
                .getId();
    }

    private AccountResponse toResponse(BankAccount account) {
        return new AccountResponse(account.getId(), account.getAccountNumber(), account.getAccountType().name(),
                account.getStatus().name(), account.getCurrency(), account.getBalance(), account.getAvailableBalance(),
                account.getDailyLimit(), account.getMonthlyLimit(), account.getBranchCode(), account.getOpenedAt(),
                account.getCustomer().getCustomerCode());
    }
}
