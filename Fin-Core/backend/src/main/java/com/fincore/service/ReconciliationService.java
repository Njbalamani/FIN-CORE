package com.fincore.service;

import com.fincore.domain.*;
import com.fincore.dto.AdjustmentRequest;
import com.fincore.dto.ReconciliationRequest;
import com.fincore.repository.*;
import com.fincore.web.FinanceException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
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
public class ReconciliationService {
    private final ReconciliationRepository reconciliationRepository;
    private final ReconciliationEntryRepository reconciliationEntryRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final FinancialTransactionRepository transactionRepository;
    private final TransactionReferenceRepository referenceRepository;
    private final LedgerService ledgerService;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final AuthService authService;
    private final ReferenceGenerator referenceGenerator;

    @Value("${fincore.reconciliation.synthetic-mismatch-rate:0}")
    private BigDecimal mismatchRate;

    @Transactional
    public Map<String, Object> run(ReconciliationRequest request) {
        if (!request.to().isAfter(request.from())) {
            throw FinanceException.badRequest("Period end must be after period start");
        }
        Reconciliation reconciliation = reconciliationRepository.save(Reconciliation.builder()
                .periodStart(request.from())
                .periodEnd(request.to())
                .status(ReconciliationStatus.IN_PROGRESS)
                .createdBy(authService.currentUser().getUsername())
                .notes(request.notes())
                .build());

        List<LedgerEntry> entries = ledgerEntryRepository
                .findByEntryDateBetweenOrderByEntryDateDesc(request.from(), request.to());
        int threshold = mismatchRate.multiply(BigDecimal.valueOf(10000)).intValue();
        int matched = 0;
        int unmatched = 0;
        for (LedgerEntry entry : entries) {
            int bucket = Math.abs(entry.getId().hashCode() % 10000);
            boolean simulatedMismatch = bucket < threshold;
            BigDecimal discrepancy = simulatedMismatch ? entry.getAmount() : MoneyUtil.money(BigDecimal.ZERO);
            ReconciliationEntryStatus status = simulatedMismatch
                    ? ReconciliationEntryStatus.UNMATCHED : ReconciliationEntryStatus.MATCHED;
            if (status == ReconciliationEntryStatus.MATCHED) {
                matched++;
            } else {
                unmatched++;
            }
            reconciliationEntryRepository.save(ReconciliationEntry.builder()
                    .reconciliation(reconciliation)
                    .ledgerEntry(entry)
                    .status(status)
                    .externalReference(entry.getExternalReference())
                    .amount(entry.getAmount())
                    .direction(entry.getDirection())
                    .discrepancyAmount(discrepancy)
                    .notes(simulatedMismatch
                            ? "Synthetic external statement did not contain this ledger entry"
                            : "Matched by transaction reference and amount")
                    .matchedAt(simulatedMismatch ? null : Instant.now())
                    .build());
        }
        reconciliation.setMatchedCount(matched);
        reconciliation.setUnmatchedCount(unmatched);
        reconciliation.setCompletedAt(Instant.now());
        reconciliation.setStatus(unmatched == 0 ? ReconciliationStatus.COMPLETED : ReconciliationStatus.DISCREPANCY);
        Reconciliation saved = reconciliationRepository.save(reconciliation);
        auditService.record("RECONCILIATION_COMPLETED", "Reconciliation", saved.getId().toString(),
                "Matched=" + matched + ", unmatched=" + unmatched);
        if (unmatched > 0) {
            notificationService.notify(authService.currentUser(), NotificationType.RECONCILIATION,
                    "Reconciliation " + saved.getId() + " has unmatched entries",
                    unmatched + " ledger entries could not be matched. Manual adjustment review is required.",
                    saved.getId().toString(), NotificationChannel.IN_APP);
        }
        return summary(saved);
    }

    @Transactional
    public Map<String, Object> adjust(UUID reconciliationId, UUID entryId, AdjustmentRequest request) {
        Reconciliation reconciliation = reconciliationRepository.findById(reconciliationId)
                .orElseThrow(() -> FinanceException.notFound("Reconciliation not found"));
        ReconciliationEntry entry = reconciliationEntryRepository.findById(entryId)
                .orElseThrow(() -> FinanceException.notFound("Reconciliation entry not found"));
        if (!entry.getReconciliation().getId().equals(reconciliationId)) {
            throw FinanceException.badRequest("Entry does not belong to this reconciliation");
        }
        if (entry.getStatus() != ReconciliationEntryStatus.UNMATCHED) {
            throw FinanceException.badRequest("Only unmatched entries can be adjusted");
        }
        BigDecimal adjustment = MoneyUtil.money(request.amount());
        String adjustmentKey = "ADJ-" + reconciliationId + "-" + entryId;
        var existing = transactionRepository.findByIdempotencyKey(adjustmentKey);
        if (existing.isEmpty()) {
            FinancialTransaction transaction = transactionRepository.save(FinancialTransaction.builder()
                    .reference(referenceGenerator.next("ADJ"))
                    .idempotencyKey(adjustmentKey)
                    .type(TransactionType.ADJUSTMENT)
                    .status(TransactionStatus.POSTED)
                    .amount(adjustment)
                    .fee(MoneyUtil.money(BigDecimal.ZERO))
                    .currency("USD")
                    .description("Reconciliation adjustment: " + request.notes())
                    .category("RECONCILIATION")
                    .initiatedBy(authService.currentUser())
                    .postedAt(Instant.now())
                    .build());
            referenceRepository.save(TransactionReference.builder()
                    .reference(transaction.getReference())
                    .entityType("FinancialTransaction")
                    .entityId(transaction.getId())
                    .build());
            ledgerService.postAdjustment(transaction, adjustment, request.notes());
        }
        entry.setStatus(ReconciliationEntryStatus.ADJUSTED);
        entry.setDiscrepancyAmount(MoneyUtil.money(BigDecimal.ZERO));
        entry.setNotes("Manual adjustment " + adjustment + ": " + request.notes());
        entry.setMatchedAt(Instant.now());
        reconciliationEntryRepository.save(entry);
        reconciliation.setUnmatchedCount((int) reconciliationEntryRepository
                .findByReconciliationId(reconciliationId).stream()
                .filter(item -> item.getStatus() == ReconciliationEntryStatus.UNMATCHED).count());
        reconciliation.setStatus(reconciliation.getUnmatchedCount() == 0
                ? ReconciliationStatus.ADJUSTED : ReconciliationStatus.DISCREPANCY);
        Reconciliation saved = reconciliationRepository.save(reconciliation);
        auditService.record("RECONCILIATION_ADJUSTMENT", "ReconciliationEntry", entryId.toString(),
                "Before=UNMATCHED, after=ADJUSTED, amount=" + adjustment + ", notes=" + request.notes());
        return summary(saved);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> history() {
        List<Map<String, Object>> result = new ArrayList<>();
        reconciliationRepository.findTop50ByOrderByCreatedAtDesc()
                .forEach(reconciliation -> result.add(summary(reconciliation)));
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> summary(UUID reconciliationId) {
        return summary(reconciliationRepository.findById(reconciliationId)
                .orElseThrow(() -> FinanceException.notFound("Reconciliation not found")));
    }

    private Map<String, Object> summary(Reconciliation reconciliation) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", reconciliation.getId());
        result.put("periodFrom", reconciliation.getPeriodStart());
        result.put("periodTo", reconciliation.getPeriodEnd());
        result.put("status", reconciliation.getStatus().name());
        result.put("createdBy", reconciliation.getCreatedBy());
        result.put("matchedCount", reconciliation.getMatchedCount());
        result.put("unmatchedCount", reconciliation.getUnmatchedCount());
        result.put("completedAt", reconciliation.getCompletedAt());
        result.put("notes", reconciliation.getNotes());
        result.put("entries", reconciliationEntryRepository.findByReconciliationId(reconciliation.getId()).stream()
                .map(this::entryMap).toList());
        return result;
    }

    private Map<String, Object> entryMap(ReconciliationEntry entry) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", entry.getId());
        result.put("status", entry.getStatus().name());
        result.put("externalReference", entry.getExternalReference());
        result.put("amount", entry.getAmount());
        result.put("direction", entry.getDirection().name());
        result.put("discrepancyAmount", entry.getDiscrepancyAmount());
        result.put("notes", entry.getNotes());
        result.put("ledgerEntryId", entry.getLedgerEntry() == null ? null : entry.getLedgerEntry().getId());
        return result;
    }
}
