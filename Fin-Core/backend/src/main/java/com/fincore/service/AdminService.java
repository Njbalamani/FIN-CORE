package com.fincore.service;

import com.fincore.domain.AuditLog;
import com.fincore.domain.TransactionStatus;
import com.fincore.domain.User;
import com.fincore.dto.CreateUserRequest;
import com.fincore.repository.AuditLogRepository;
import com.fincore.repository.FinancialTransactionRepository;
import com.fincore.repository.UserRepository;
import com.fincore.web.FinanceException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminService {
    private final UserRepository userRepository;
    private final AuditLogRepository auditLogRepository;
    private final FinancialTransactionRepository transactionRepository;
    private final LedgerService ledgerService;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    @Transactional
    public Map<String, Object> createUser(CreateUserRequest request) {
        if (userRepository.existsByUsername(request.username()) || userRepository.existsByEmail(request.email())) {
            throw FinanceException.conflict("Username or email already exists");
        }
        User user = userRepository.save(User.builder()
                .username(request.username())
                .email(request.email())
                .passwordHash(passwordEncoder.encode(request.password()))
                .fullName(request.fullName())
                .role(request.role())
                .enabled(true)
                .locked(false)
                .mfaEnabled(false)
                .failedLoginAttempts(0)
                .build());
        auditService.record("USER_CREATED", "User", user.getId().toString(), "Role=" + request.role());
        return userMap(user);
    }

    @Transactional
    public Map<String, Object> unlock(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> FinanceException.notFound("User not found"));
        user.setLocked(false);
        user.setFailedLoginAttempts(0);
        userRepository.save(user);
        auditService.record("USER_UNLOCKED", "User", user.getId().toString(),
                "Account unlocked and failed login attempts reset");
        return userMap(user);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> users() {
        return userRepository.findAll().stream().map(this::userMap).toList();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> audit() {
        return auditLogRepository.findTop200ByOrderByCreatedAtDesc().stream().map(this::auditMap).toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> integrity() {
        var posted = transactionRepository.findAll().stream()
                .filter(transaction -> transaction.getStatus() == TransactionStatus.POSTED).toList();
        int balanced = 0;
        int imbalanced = 0;
        for (var transaction : posted) {
            if (ledgerService.verifyTransaction(transaction.getId()).balanced()) {
                balanced++;
            } else {
                imbalanced++;
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("postedTransactions", posted.size());
        result.put("balanced", balanced);
        result.put("imbalanced", imbalanced);
        result.put("integrityOk", imbalanced == 0);
        return result;
    }

    private Map<String, Object> userMap(User user) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", user.getId());
        result.put("username", user.getUsername());
        result.put("email", user.getEmail());
        result.put("fullName", user.getFullName());
        result.put("role", user.getRole().name());
        result.put("enabled", user.isEnabled());
        result.put("locked", user.isLocked());
        result.put("failedLoginAttempts", user.getFailedLoginAttempts());
        result.put("lastLoginAt", user.getLastLoginAt());
        return result;
    }

    private Map<String, Object> auditMap(AuditLog log) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", log.getId());
        result.put("actor", log.getActorUsername());
        result.put("action", log.getAction());
        result.put("entityType", log.getEntityType());
        result.put("entityId", log.getEntityId());
        result.put("details", log.getDetails());
        result.put("outcome", log.getOutcome());
        result.put("timestamp", log.getCreatedAt());
        return result;
    }
}
