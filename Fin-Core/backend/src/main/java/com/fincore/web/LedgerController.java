package com.fincore.web;

import com.fincore.domain.LedgerAccount;
import com.fincore.domain.LedgerEntry;
import com.fincore.repository.LedgerEntryRepository;
import com.fincore.service.LedgerService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/ledger")
@RequiredArgsConstructor
public class LedgerController {
    private final LedgerService ledgerService;
    private final LedgerEntryRepository ledgerEntryRepository;

    @GetMapping("/accounts")
    public List<LedgerAccount> accounts() {
        return ledgerService.trialBalanceAccounts();
    }

    @GetMapping("/entries")
    public List<LedgerEntry> entries(@RequestParam Instant from, @RequestParam Instant to) {
        return ledgerEntryRepository.findByEntryDateBetweenOrderByEntryDateDesc(from, to);
    }

    @GetMapping("/transactions/{reference}/balance")
    public LedgerService.BalanceCheck balance(@PathVariable String reference) {
        return ledgerService.verifyTransactionByReference(reference);
    }

    @GetMapping("/trial-balance")
    public Map<String, Map<String, Object>> trialBalance() {
        return ledgerService.trialBalanceReport();
    }
}
