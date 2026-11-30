package com.fincore.web;

import com.fincore.dto.AuthResponse;
import com.fincore.dto.LoginRequest;
import com.fincore.dto.RegisterCustomerRequest;
import com.fincore.service.AuthService;
import com.fincore.service.CustomerService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService authService;
    private final CustomerService customerService;

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(@Valid @RequestBody RegisterCustomerRequest request) {
        var customer = customerService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "customerCode", customer.getCustomerCode(),
                "username", customer.getUser().getUsername(),
                "kycStatus", customer.getKycStatus().name()));
    }

    @GetMapping("/me")
    public Map<String, Object> me() {
        var user = authService.currentUser();
        return Map.of("username", user.getUsername(), "role", user.getRole().name(),
                "fullName", user.getFullName(), "email", user.getEmail());
    }
}
