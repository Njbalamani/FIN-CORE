package com.fincore.service;

import com.fincore.domain.*;
import com.fincore.dto.RegisterCustomerRequest;
import com.fincore.repository.CustomerRepository;
import com.fincore.repository.UserRepository;
import com.fincore.web.FinanceException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CustomerService {
    private final CustomerRepository customerRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final ReferenceGenerator referenceGenerator;
    private final AuditService auditService;
    private final NotificationService notificationService;

    @Transactional
    public Customer register(RegisterCustomerRequest request) {
        if (userRepository.existsByUsername(request.username()) || userRepository.existsByEmail(request.email())) {
            throw FinanceException.conflict("Username or email already registered");
        }
        User user = userRepository.save(User.builder()
                .username(request.username())
                .email(request.email())
                .passwordHash(passwordEncoder.encode(request.password()))
                .fullName(request.fullName())
                .role(Role.CUSTOMER)
                .enabled(true)
                .locked(false)
                .mfaEnabled(false)
                .failedLoginAttempts(0)
                .build());
        Customer customer = customerRepository.save(Customer.builder()
                .customerCode(referenceGenerator.customerNumber())
                .user(user)
                .firstName(request.firstName())
                .lastName(request.lastName())
                .email(request.email())
                .phone(request.phone())
                .addressLine(request.addressLine())
                .city(request.city())
                .country(request.country())
                .kycStatus(KycStatus.PENDING)
                .verificationStatus(KycStatus.PENDING)
                .riskTier("STANDARD")
                .build());
        auditService.record("CUSTOMER_REGISTERED", "Customer", customer.getId().toString(),
                "Self registration username=" + request.username());
        notificationService.notify(user, NotificationType.SECURITY_ALERT, "Welcome to FinCore",
                "Your sandbox account was created. Keep your credentials secure.", null, NotificationChannel.BOTH);
        return customer;
    }

    @Transactional(readOnly = true)
    public Customer get(UUID customerId) {
        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> FinanceException.notFound("Customer not found"));
        assertCanView(customer);
        return customer;
    }

    @Transactional(readOnly = true)
    public List<Customer> list() {
        if (isCustomerRole()) {
            return customerRepository.findByUserId(currentUserId())
                    .map(java.util.List::of)
                    .orElseGet(java.util.List::of);
        }
        return customerRepository.findAll();
    }

    @Transactional
    public Customer verify(UUID customerId, KycStatus status) {
        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> FinanceException.notFound("Customer not found"));
        customer.setKycStatus(status);
        customer.setVerificationStatus(status);
        customer.setVerifiedAt(status == KycStatus.VERIFIED ? Instant.now() : null);
        Customer saved = customerRepository.save(customer);
        auditService.record("CUSTOMER_VERIFICATION_UPDATED", "Customer", customerId.toString(), "Status=" + status);
        return saved;
    }

    private void assertCanView(Customer customer) {
        if (isCustomerRole() && (customer.getUser() == null
                || !customer.getUser().getId().equals(currentUserId()))) {
            throw FinanceException.forbidden("Customers may only view their own profile");
        }
    }

    private boolean isCustomerRole() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals(Role.CUSTOMER.authority()));
    }

    private UUID currentUserId() {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByUsername(username)
                .orElseThrow(() -> FinanceException.notFound("User not found"))
                .getId();
    }

    public record CustomerActivity(String customerCode, String status, String accountCount) {
    }
}
