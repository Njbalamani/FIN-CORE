package com.fincore.service;

import com.fincore.domain.*;
import com.fincore.repository.BankAccountRepository;
import com.fincore.repository.LedgerAccountRepository;
import com.fincore.repository.LedgerEntryRepository;
import com.fincore.web.FinanceException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class LedgerService {
    public static final String CASH_CODE = "GL-CASH-USD";
    public static final String FEES_CODE = "GL-FEES-INCOME";
    public static final String ADJUSTMENT_CODE = "GL-RECON-ADJUSTMENTS";

    private final LedgerAccountRepository ledgerAccountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final com.fincore.repository.FinancialTransactionRepository transactionRepository;
    @SuppressWarnings("unused")
    private final BankAccountRepository bankAccountRepository;

    public LedgerAccount require(String code) {
        return ledgerAccountRepository.findByCode(code)
                .orElseThrow(() -> FinanceException.notFound("Ledger account not found: " + code));
    }

    public LedgerAccount customerAccount(BankAccount account) {
        String code = "CUST-" + account.getAccountNumber();
        return ledgerAccountRepository.findByCode(code).orElseGet(() -> ledgerAccountRepository.save(LedgerAccount.builder()
                .code(code)
                .name("Customer account " + account.getAccountNumber())
                .type(LedgerAccountType.LIABILITY)
                .normalBalance(EntryDirection.CREDIT)
                .currency(account.getCurrency())
                .active(true)
                .description("Customer deposit liability for " + account.getAccountNumber())
                .build()));
    }

    @Transactional
    public void post(FinancialTransaction tx, BigDecimal amount, BigDecimal fee) {
        BigDecimal principal = MoneyUtil.money(amount);
        BigDecimal feeAmount = MoneyUtil.money(fee);
        BankAccount source = tx.getSourceAccount();
        BankAccount target = tx.getTargetAccount();
        List<LedgerEntry> entries = new ArrayList<>();

        switch (tx.getType()) {
            case DEPOSIT -> {
                entries.add(entry(tx, require(CASH_CODE), EntryDirection.DEBIT, principal, "Cash received"));
                entries.add(entry(tx, customerAccount(target), EntryDirection.CREDIT, principal, "Customer deposit"));
                addFee(entries, tx, customerAccount(target), feeAmount, "Deposit fee");
            }
            case WITHDRAWAL -> {
                entries.add(entry(tx, customerAccount(source), EntryDirection.DEBIT,
                        principal.add(feeAmount), "Customer withdrawal"));
                entries.add(entry(tx, require(CASH_CODE), EntryDirection.CREDIT, principal, "Cash paid out"));
                if (feeAmount.compareTo(BigDecimal.ZERO) > 0) {
                    entries.add(entry(tx, require(FEES_CODE), EntryDirection.CREDIT, feeAmount, "Withdrawal fee"));
                }
            }
            case TRANSFER, PAYMENT -> {
                entries.add(entry(tx, customerAccount(target), EntryDirection.DEBIT, principal,
                        "Internal transfer received"));
                entries.add(entry(tx, customerAccount(source), EntryDirection.CREDIT, principal,
                        "Internal transfer sent"));
                addFee(entries, tx, customerAccount(source), feeAmount, "Transfer fee");
            }
            case ADJUSTMENT -> throw FinanceException.badRequest("Use postAdjustment for manual adjustments");
        }
        verifyBalanced(entries);
        ledgerEntryRepository.saveAll(entries);
    }

    @Transactional
    public void postReversal(FinancialTransaction original, FinancialTransaction reversal) {
        List<LedgerEntry> entries = new ArrayList<>();
        for (LedgerEntry originalEntry : ledgerEntryRepository.findByTransactionId(original.getId())) {
            EntryDirection opposite = originalEntry.getDirection() == EntryDirection.DEBIT
                    ? EntryDirection.CREDIT : EntryDirection.DEBIT;
            entries.add(entry(reversal, originalEntry.getLedgerAccount(), opposite, originalEntry.getAmount(),
                    "Reversal of " + original.getReference()));
        }
        if (entries.isEmpty()) {
            throw FinanceException.badRequest("Original transaction has no ledger entries to reverse");
        }
        verifyBalanced(entries);
        ledgerEntryRepository.saveAll(entries);
    }

    @Transactional
    public void postAdjustment(FinancialTransaction tx, BigDecimal amount, String notes) {
        BigDecimal value = MoneyUtil.money(amount);
        List<LedgerEntry> entries = List.of(
                entry(tx, require(ADJUSTMENT_CODE), EntryDirection.DEBIT, value, notes),
                entry(tx, require(CASH_CODE), EntryDirection.CREDIT, value, notes));
        verifyBalanced(entries);
        ledgerEntryRepository.saveAll(entries);
    }

    public BalanceCheck verifyTransaction(UUID transactionId) {
        BigDecimal debits = BigDecimal.ZERO;
        BigDecimal credits = BigDecimal.ZERO;
        for (LedgerEntry entry : ledgerEntryRepository.findByTransactionId(transactionId)) {
            if (entry.getDirection() == EntryDirection.DEBIT) {
                debits = debits.add(entry.getAmount());
            } else {
                credits = credits.add(entry.getAmount());
            }
        }
        return new BalanceCheck(transactionId, MoneyUtil.money(debits), MoneyUtil.money(credits),
                debits.compareTo(credits) == 0);
    }

    public List<LedgerAccount> trialBalanceAccounts() {
        return ledgerAccountRepository.findAllByActiveTrueOrderByCode();
    }

    public BalanceCheck verifyTransactionByReference(String reference) {
        var transaction = transactionRepository.findByReference(reference)
                .orElseThrow(() -> FinanceException.notFound("Transaction not found: " + reference));
        return verifyTransaction(transaction.getId());
    }

    public Map<String, Map<String, Object>> trialBalanceReport() {
        Map<String, Map<String, Object>> result = new LinkedHashMap<>();
        for (LedgerAccount account : ledgerAccountRepository.findAllByActiveTrueOrderByCode()) {
            BigDecimal debits = MoneyUtil.money(ledgerEntryRepository.sumByAccountAndDirection(
                    account.getId(), EntryDirection.DEBIT));
            BigDecimal credits = MoneyUtil.money(ledgerEntryRepository.sumByAccountAndDirection(
                    account.getId(), EntryDirection.CREDIT));
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("code", account.getCode());
            values.put("name", account.getName());
            values.put("type", account.getType().name());
            values.put("debits", debits);
            values.put("credits", credits);
            values.put("net", MoneyUtil.money(debits.subtract(credits)));
            result.put(account.getCode(), values);
        }
        return result;
    }

    private void addFee(List<LedgerEntry> entries, FinancialTransaction tx, LedgerAccount customer,
                        BigDecimal fee, String description) {
        if (fee.compareTo(BigDecimal.ZERO) > 0) {
            entries.add(entry(tx, customer, EntryDirection.DEBIT, fee, description));
            entries.add(entry(tx, require(FEES_CODE), EntryDirection.CREDIT, fee, description));
        }
    }

    private LedgerEntry entry(FinancialTransaction tx, LedgerAccount account, EntryDirection direction,
                              BigDecimal amount, String description) {
        return LedgerEntry.builder()
                .transaction(tx)
                .ledgerAccount(account)
                .direction(direction)
                .amount(MoneyUtil.money(amount))
                .currency(tx.getCurrency())
                .entryDate(Instant.now())
                .description(description)
                .externalReference(tx.getReference())
                .build();
    }

    private void verifyBalanced(List<LedgerEntry> entries) {
        BigDecimal debits = BigDecimal.ZERO;
        BigDecimal credits = BigDecimal.ZERO;
        for (LedgerEntry entry : entries) {
            if (entry.getDirection() == EntryDirection.DEBIT) {
                debits = debits.add(entry.getAmount());
            } else {
                credits = credits.add(entry.getAmount());
            }
        }
        if (debits.compareTo(credits) != 0) {
            throw new IllegalStateException("Double-entry imbalance: debits=" + debits + ", credits=" + credits);
        }
    }

    public record BalanceCheck(UUID transactionId, BigDecimal debits, BigDecimal credits, boolean balanced) {
    }
}
