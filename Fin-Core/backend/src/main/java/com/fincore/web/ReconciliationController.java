package com.fincore.web;

import com.fincore.dto.AdjustmentRequest;
import com.fincore.dto.ReconciliationRequest;
import com.fincore.service.ReconciliationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/reconciliation")
@RequiredArgsConstructor
public class ReconciliationController {
    private final ReconciliationService reconciliationService;

    @PostMapping("/run")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','BANK_ADMIN','BRANCH_MANAGER','FINANCIAL_OFFICER')")
    public Map<String, Object> run(@Valid @RequestBody ReconciliationRequest request) {
        return reconciliationService.run(request);
    }

    @PostMapping("/{id}/entries/{entryId}/adjust")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','BANK_ADMIN','FINANCIAL_OFFICER')")
    public Map<String, Object> adjust(@PathVariable UUID id, @PathVariable UUID entryId,
                                      @Valid @RequestBody AdjustmentRequest request) {
        return reconciliationService.adjust(id, entryId, request);
    }

    @GetMapping("/history")
    public List<Map<String, Object>> history() {
        return reconciliationService.history();
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable UUID id) {
        return reconciliationService.summary(id);
    }
}
