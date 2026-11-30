package com.fincore.service;

import com.fincore.domain.AuditLog;
import com.fincore.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuditService {
    private final AuditLogRepository auditLogRepository;

    public void record(String action, String entityType, String entityId, String details, String outcome) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String username = auth != null && auth.isAuthenticated() ? auth.getName() : "system";
        UUID actorId = null;
        if (auth != null && auth.getPrincipal() instanceof com.fincore.security.AuthenticatedUser principal) {
            actorId = principal.id();
        }
        recordAs(actorId, username, action, entityType, entityId, details, outcome);
    }

    public void recordAs(UUID actorId, String actorUsername, String action, String entityType, String entityId,
                         String details, String outcome) {
        String ip = null;
        String userAgent = null;
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            ip = attributes.getRequest().getRemoteAddr();
            userAgent = attributes.getRequest().getHeader("User-Agent");
            if (userAgent != null && userAgent.length() > 300) {
                userAgent = userAgent.substring(0, 300);
            }
        }
        auditLogRepository.save(AuditLog.builder()
                .actorId(actorId)
                .actorUsername(actorUsername)
                .action(action)
                .entityType(entityType)
                .entityId(entityId)
                .details(details)
                .ipAddress(ip)
                .userAgent(userAgent)
                .outcome(outcome)
                .build());
    }

    public void record(String action, String entityType, String entityId, String details) {
        record(action, entityType, entityId, details, "SUCCESS");
    }
}
