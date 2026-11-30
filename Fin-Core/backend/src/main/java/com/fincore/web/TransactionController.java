package com.fincore.web;

import com.fincore.dto.TransactionRequest;
import com.fincore.dto.TransactionResponse;
import com.fincore.service.TransactionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/transactions")
@RequiredArgsConstructor
public class TransactionController {
    private final TransactionService transactionService;

    @PostMapping("/deposit")
    public TransactionResponse deposit(@Valid @RequestBody TransactionRequest request) {
        return transactionService.deposit(request.sourceAccountNumber() != null
                ? request.sourceAccountNumber() : request.targetAccountNumber(), request.amount(),
                request.idempotencyKey(), request.description(), request.category());
    }

    @PostMapping("/withdraw")
    public TransactionResponse withdraw(@Valid @RequestBody TransactionRequest request) {
        return transactionService.withdraw(request.sourceAccountNumber(), request.amount(),
                request.idempotencyKey(), request.description(), request.category());
    }

    @PostMapping("/transfer")
    public TransactionResponse transfer(@Valid @RequestBody TransactionRequest request) {
        return transactionService.transfer(request.sourceAccountNumber(), request.targetAccountNumber(),
                request.amount(), request.idempotencyKey(), request.description(), request.category());
    }

    @GetMapping("/recent")
    public List<TransactionResponse> recent() {
        return transactionService.recent();
    }

    @GetMapping("/{reference}")
    public TransactionResponse get(@PathVariable String reference) {
        return transactionService.get(reference);
    }

    @PostMapping("/{reference}/reverse")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','BANK_ADMIN','FINANCIAL_OFFICER')")
    public TransactionResponse reverse(@PathVariable String reference, @RequestParam String reason) {
        return transactionService.reverse(reference, reason);
    }
}
