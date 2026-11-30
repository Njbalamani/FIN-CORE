package com.fincore.web;

import com.fincore.dto.CreateUserRequest;
import com.fincore.service.AdminService;
import com.fincore.service.AnalyticsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {
    private final AdminService adminService;
    private final AnalyticsService analyticsService;

    @GetMapping("/users")
    public List<Map<String, Object>> users() {
        return adminService.users();
    }

    @PostMapping("/users")
    public Map<String, Object> createUser(@Valid @RequestBody CreateUserRequest request) {
        return adminService.createUser(request);
    }

    @PostMapping("/users/{id}/unlock")
    public Map<String, Object> unlock(@PathVariable UUID id) {
        return adminService.unlock(id);
    }

    @GetMapping("/audit")
    public List<Map<String, Object>> audit() {
        return adminService.audit();
    }

    @GetMapping("/integrity")
    public Map<String, Object> integrity() {
        return adminService.integrity();
    }

    @GetMapping("/ledger-balances")
    public List<Map<String, Object>> ledgerBalances() {
        return analyticsService.ledgerBalances();
    }
}
