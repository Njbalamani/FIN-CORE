package com.fincore.web;

import com.fincore.domain.AccountStatus;
import com.fincore.dto.AccountResponse;
import com.fincore.dto.CreateAccountRequest;
import com.fincore.dto.TransactionResponse;
import com.fincore.service.AccountService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/accounts")
@RequiredArgsConstructor
public class AccountController {
    private final AccountService accountService;

    @PostMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','BANK_ADMIN','BRANCH_MANAGER','FINANCIAL_OFFICER')")
    public AccountResponse create(@Valid @RequestBody CreateAccountRequest request) {
        return accountService.create(request);
    }

    @GetMapping
    public List<AccountResponse> list() {
        return accountService.list();
    }

    @GetMapping("/{accountNumber}")
    public AccountResponse get(@PathVariable String accountNumber) {
        return accountService.get(accountNumber);
    }

    @PatchMapping("/{accountNumber}/status")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','BANK_ADMIN','BRANCH_MANAGER')")
    public AccountResponse changeStatus(@PathVariable String accountNumber, @RequestParam AccountStatus status) {
        return accountService.changeStatus(accountNumber, status);
    }

    @GetMapping("/{accountNumber}/statement")
    public List<TransactionResponse> statement(@PathVariable String accountNumber,
                                               @RequestParam(required = false) Instant from,
                                               @RequestParam(required = false) Instant to) {
        Instant end = to == null ? Instant.now().plusSeconds(86400) : to;
        Instant start = from == null ? Instant.now().minusSeconds(30L * 86400) : from;
        return accountService.statement(accountNumber, start, end);
    }
}
