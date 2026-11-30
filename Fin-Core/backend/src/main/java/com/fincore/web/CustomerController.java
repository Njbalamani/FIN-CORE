package com.fincore.web;

import com.fincore.domain.Customer;
import com.fincore.domain.KycStatus;
import com.fincore.dto.TransactionResponse;
import com.fincore.service.CustomerService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/customers")
@RequiredArgsConstructor
public class CustomerController {
    private final CustomerService customerService;

    @GetMapping
    public List<Customer> list() {
        return customerService.list();
    }

    @GetMapping("/{id}")
    public Customer get(@PathVariable UUID id) {
        return customerService.get(id);
    }

    @PostMapping("/{id}/verify")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','BANK_ADMIN','BRANCH_MANAGER','FINANCIAL_OFFICER')")
    public Customer verify(@PathVariable UUID id, @RequestParam KycStatus status) {
        return customerService.verify(id, status);
    }

    @GetMapping("/{id}/activity")
    public Map<String, Object> activity(@PathVariable UUID id) {
        Customer customer = customerService.get(id);
        return Map.of("customerCode", customer.getCustomerCode(), "kycStatus", customer.getKycStatus().name(),
                "verificationStatus", customer.getVerificationStatus().name(), "riskTier", customer.getRiskTier());
    }
}
