package com.fincore.dto;

public record AuthResponse(String token, String tokenType, long expiresInSeconds, String username, String role) {
}
