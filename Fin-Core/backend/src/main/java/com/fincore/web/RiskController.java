package com.fincore.web;

import com.fincore.domain.InvestigationCase;
import com.fincore.dto.CaseUpdateRequest;
import com.fincore.repository.RiskAssessmentRepository;
import com.fincore.service.RiskEngine;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/risk")
@RequiredArgsConstructor
public class RiskController {
    private final RiskEngine riskEngine;
    private final RiskAssessmentRepository riskAssessmentRepository;

    @GetMapping("/assessments")
    public List<?> assessments() {
        return riskAssessmentRepository.findTop100ByOrderByCreatedAtDesc();
    }

    @GetMapping("/cases")
    public List<InvestigationCase> cases() {
        return riskEngine.cases();
    }

    @PatchMapping("/cases/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','BANK_ADMIN','FINANCIAL_OFFICER')")
    public InvestigationCase updateCase(@PathVariable UUID id, @Valid @RequestBody CaseUpdateRequest request) {
        String reviewer = org.springframework.security.core.context.SecurityContextHolder.getContext()
                .getAuthentication().getName();
        return riskEngine.updateCase(id, request, reviewer);
    }

    @GetMapping("/summary")
    public Map<String, Object> summary() {
        return Map.of("assessments", riskAssessmentRepository.count(), "cases", riskEngine.cases().size());
    }
}
