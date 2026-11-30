package com.fincore.service;

import com.fincore.domain.AccountStatus;
import com.fincore.domain.EntryDirection;
import com.fincore.domain.TransactionStatus;
import com.fincore.domain.TransactionType;
import com.fincore.repository.*;
import com.fincore.repository.FinancialTransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AnalyticsService {
    private final FinancialTransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final BankAccountRepository bankAccountRepository;
    private final ReconciliationRepository reconciliationRepository;
    private final RiskAssessmentRepository riskAssessmentRepository;
    private final InvestigationCaseRepository investigationCaseRepository;

    @Transactional(readOnly = true)
    public Map<String, Object> dashboard(Instant from, Instant to) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("periodFrom", from);
        result.put("periodTo", to);
        result.put("totalTransactionVolume", transactionRepository.sumByStatus(TransactionStatus.POSTED, from, to));
        result.put("deposits", transactionRepository.sumByTypeAndStatus(TransactionType.DEPOSIT,
                TransactionStatus.POSTED, from, to));
        result.put("withdrawals", transactionRepository.sumByTypeAndStatus(TransactionType.WITHDRAWAL,
                TransactionStatus.POSTED, from, to));
        result.put("transferVolume", transactionRepository.sumByTypeAndStatus(TransactionType.TRANSFER,
                TransactionStatus.POSTED, from, to).add(transactionRepository.sumByTypeAndStatus(
                TransactionType.PAYMENT, TransactionStatus.POSTED, from, to)));
        result.put("failedTransactionVolume", transactionRepository.sumByStatus(TransactionStatus.FAILED, from, to));
        result.put("ledgerDebits", ledgerEntryRepository.sumByDirection(EntryDirection.DEBIT, from, to));
        result.put("ledgerCredits", ledgerEntryRepository.sumByDirection(EntryDirection.CREDIT, from, to));
        result.put("activeAccounts", bankAccountRepository.findAll().stream()
                .filter(account -> account.getStatus() == AccountStatus.ACTIVE).count());
        result.put("totalAccountBalance", bankAccountRepository.sumActiveBalances());
        var latestReconciliation = reconciliationRepository.findTop50ByOrderByCreatedAtDesc().stream().findFirst();
        result.put("reconciliationStatus", latestReconciliation.map(value -> value.getStatus().name()).orElse("NONE"));
        result.put("openRiskCases", investigationCaseRepository.findByOrderByCreatedAtDesc().stream()
                .filter(caseItem -> caseItem.getStatus().name().equals("OPEN")
                        || caseItem.getStatus().name().equals("IN_REVIEW")).count());
        result.put("avgRiskScore", riskAssessmentRepository.findTop100ByOrderByCreatedAtDesc().stream()
                .mapToInt(value -> value.getScore()).average().orElse(0));
        result.put("byType", transactionRepository.totalsByType(from, to).stream().map(total -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("type", total.getType().name());
            item.put("total", total.getTotal());
            return item;
        }).toList());
        Map<String, BigDecimal> monthly = new java.util.TreeMap<>();
        for (FinancialTransactionRepository.MonthlyAmount amount : transactionRepository.monthlyAmounts(from)) {
            String period = java.time.YearMonth.from(amount.getCreatedAt().atZone(java.time.ZoneOffset.UTC)).toString();
            monthly.merge(period, amount.getAmount(), BigDecimal::add);
        }
        result.put("monthlyTrends", monthly.entrySet().stream().map(entry -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("period", entry.getKey());
            item.put("total", entry.getValue());
            return item;
        }).toList());
        return result;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> ledgerBalances() {
        return ledgerEntryRepository.totalsByTransaction().stream().map(balance -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("reference", balance.getReference());
            item.put("netAmount", balance.getTotal());
            return item;
        }).toList();
    }
}
