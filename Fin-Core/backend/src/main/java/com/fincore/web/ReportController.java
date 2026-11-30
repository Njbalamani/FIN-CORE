package com.fincore.web;

import com.fincore.dto.TransactionResponse;
import com.fincore.service.AccountService;
import com.fincore.service.LedgerService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
public class ReportController {
    private final AccountService accountService;
    private final LedgerService ledgerService;

    @GetMapping("/statement/{accountNumber}")
    public Map<String, Object> statement(@PathVariable String accountNumber,
                                         @RequestParam(required = false) Instant from,
                                         @RequestParam(required = false) Instant to) {
        Instant end = to == null ? Instant.now().plus(1, ChronoUnit.DAYS) : to;
        Instant start = from == null ? Instant.now().minus(365, ChronoUnit.DAYS) : from;
        List<TransactionResponse> transactions = accountService.statement(accountNumber, start, end);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("accountNumber", accountNumber);
        result.put("periodFrom", start);
        result.put("periodTo", end);
        result.put("transactions", transactions);
        result.put("totalCredits", transactions.stream()
                .filter(transaction -> transaction.type().equals("DEPOSIT")
                        || transaction.type().equals("TRANSFER")
                        || transaction.type().equals("PAYMENT"))
                .map(TransactionResponse::amount)
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add));
        return result;
    }

    @GetMapping("/trial-balance")
    public Map<String, Map<String, Object>> trialBalance() {
        return ledgerService.trialBalanceReport();
    }
}
