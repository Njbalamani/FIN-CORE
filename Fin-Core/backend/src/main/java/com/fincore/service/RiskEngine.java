package com.fincore.service;

import com.fincore.domain.*;
import com.fincore.dto.CaseUpdateRequest;
import com.fincore.repository.InvestigationCaseRepository;
import com.fincore.repository.RiskAssessmentRepository;
import com.fincore.web.FinanceException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RiskEngine {
    private static final String MODEL_VERSION = "fincore-rules-1.0";

    private final RiskAssessmentRepository riskAssessmentRepository;
    private final InvestigationCaseRepository caseRepository;
    private final com.fincore.repository.FinancialTransactionRepository transactionRepository;
    private final ReferenceGenerator referenceGenerator;
    private final NotificationService notificationService;
    private final AuditService auditService;

    @Value("${fincore.risk.high-value-threshold:25000}")
    private BigDecimal highValueThreshold;
    @Value("${fincore.risk.medium-value-threshold:10000}")
    private BigDecimal mediumValueThreshold;
    @Value("${fincore.risk.repeated-window-minutes:15}")
    private long repeatedWindowMinutes;
    @Value("${fincore.risk.repeated-count-threshold:3}")
    private long repeatedCountThreshold;
    @Value("${fincore.risk.auto-case-score:75}")
    private int autoCaseScore;

    @Transactional
    public RiskAssessment evaluate(FinancialTransaction transaction) {
        List<String> indicators = new ArrayList<>();
        int score = 0;
        if (transaction.getAmount().compareTo(highValueThreshold) >= 0) {
            indicators.add("HIGH_VALUE_TRANSACTION");
            score += 40;
        } else if (transaction.getAmount().compareTo(mediumValueThreshold) >= 0) {
            indicators.add("ABOVE_MEDIUM_VALUE");
            score += 15;
        }
        Instant windowStart = Instant.now().minusSeconds(repeatedWindowMinutes * 60);
        if (transaction.getSourceAccount() != null) {
            long count = transactionRepository
                    .countBySourceAccountIdAndCreatedAtAfter(transaction.getSourceAccount().getId(), windowStart);
            if (count >= repeatedCountThreshold) {
                indicators.add("REPEATED_ACTIVITY");
                score += 25;
            }
            if (transaction.getTargetAccount() != null) {
                long pairCount = transactionRepository
                        .countBySourceAccountIdAndTargetAccountIdAndCreatedAtAfter(
                                transaction.getSourceAccount().getId(), transaction.getTargetAccount().getId(), windowStart);
                if (pairCount >= repeatedCountThreshold) {
                    indicators.add("REPEATED_RECIPIENT");
                    score += 15;
                }
            }
        }
        int hour = Instant.now().atZone(ZoneOffset.UTC).getHour();
        if (hour >= 0 && hour < 5) {
            indicators.add("OUT_OF_HOURS_ACTIVITY");
            score += 10;
        }
        score = Math.min(score, 100);
        RiskLevel level = score >= 60 ? RiskLevel.HIGH : score >= 25 ? RiskLevel.MEDIUM : RiskLevel.LOW;

        RiskAssessment assessment = riskAssessmentRepository.save(RiskAssessment.builder()
                .transaction(transaction)
                .score(score)
                .level(level)
                .indicators(String.join(",", indicators))
                .modelVersion(MODEL_VERSION)
                .build());

        if (score >= autoCaseScore) {
            InvestigationCase investigationCase = caseRepository.save(InvestigationCase.builder()
                    .caseNumber(referenceGenerator.next("CASE"))
                    .riskAssessment(assessment)
                    .status(CaseStatus.OPEN)
                    .priority(CasePriority.HIGH)
                    .openedBy("risk-engine")
                    .openedAt(Instant.now())
                    .notes("Automated indicators require human review: " + String.join(", ", indicators))
                    .build());
            auditService.record("CASE_AUTO_OPENED", "InvestigationCase", investigationCase.getId().toString(),
                    "Score " + score + " for " + transaction.getReference());
            notificationService.notifyRole(Role.FINANCIAL_OFFICER, NotificationType.RISK_ALERT,
                    "Investigation " + investigationCase.getCaseNumber() + " requires review",
                    "Automated monitoring raised indicators for transaction " + transaction.getReference()
                            + ". Human review is required; no conclusion has been made.",
                    transaction.getReference());
        }
        return assessment;
    }

    @Transactional
    public InvestigationCase updateCase(UUID caseId, CaseUpdateRequest request, String reviewer) {
        InvestigationCase investigationCase = caseRepository.findById(caseId)
                .orElseThrow(() -> FinanceException.notFound("Investigation case not found"));
        if (request.status() != null) {
            investigationCase.setStatus(request.status());
        }
        if (request.assignedTo() != null) {
            investigationCase.setAssignedTo(request.assignedTo());
        }
        if (request.notes() != null) {
            investigationCase.setNotes(request.notes());
        }
        if (request.resolution() != null) {
            investigationCase.setResolution(request.resolution());
        }
        if (request.status() == CaseStatus.RESOLVED || request.status() == CaseStatus.CLOSED) {
            investigationCase.setClosedAt(Instant.now());
        }
        InvestigationCase saved = caseRepository.save(investigationCase);
        auditService.record("CASE_UPDATED", "InvestigationCase", caseId.toString(),
                "Reviewer=" + reviewer + ", status=" + saved.getStatus());
        return saved;
    }

    public List<InvestigationCase> cases() {
        return caseRepository.findByOrderByCreatedAtDesc();
    }

}
