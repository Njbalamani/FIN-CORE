package com.fincore.service;

import com.fincore.domain.User;
import com.fincore.dto.AuthResponse;
import com.fincore.dto.LoginRequest;
import com.fincore.repository.UserRepository;
import com.fincore.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AuthService {
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final AuditService auditService;

    @Value("${fincore.security.max-failed-logins:5}")
    private int maxFailedLogins;

    public AuthResponse login(LoginRequest request) {
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.username(), request.password()));
        } catch (BadCredentialsException exception) {
            registerFailedLogin(request.username());
            throw exception;
        }
        User user = userRepository.findByUsername(request.username())
                .orElseThrow(() -> new IllegalStateException("Authenticated user missing"));
        user.setLastLoginAt(Instant.now());
        user.setFailedLoginAttempts(0);
        userRepository.save(user);
        auditService.recordAs(user.getId(), user.getUsername(), "LOGIN", "User", user.getId().toString(),
                "Successful authentication", "SUCCESS");
        return new AuthResponse(jwtService.generateToken((org.springframework.security.core.userdetails.UserDetails)
                authentication.getPrincipal()), "Bearer", jwtService.expirationSeconds(),
                user.getUsername(), user.getRole().name());
    }

    private void registerFailedLogin(String username) {
        Optional<User> existing = userRepository.findByUsername(username);
        if (existing.isEmpty()) {
            auditService.recordAs(null, username, "LOGIN_FAILED", "User", "unknown",
                    "username=" + username, "FAILURE");
            return;
        }
        User user = existing.get();
        int attempts = user.getFailedLoginAttempts() + 1;
        user.setFailedLoginAttempts(attempts);
        if (attempts >= maxFailedLogins) {
            user.setLocked(true);
        }
        userRepository.save(user);
        auditService.recordAs(user.getId(), user.getUsername(), "LOGIN_FAILED", "User", user.getId().toString(),
                "username=" + user.getUsername(), "FAILURE");
    }

    @Transactional(readOnly = true)
    public User currentUser() {
        var authentication = org.springframework.security.core.context.SecurityContextHolder.getContext()
                .getAuthentication();
        return userRepository.findByUsername(authentication.getName())
                .orElseThrow(() -> new IllegalStateException("User not found"));
    }
}
