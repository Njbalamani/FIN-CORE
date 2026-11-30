package com.fincore.dto;

import com.fincore.domain.Role;
import jakarta.validation.constraints.*;

public record CreateUserRequest(
        @NotBlank @Size(max = 80) String username,
        @NotBlank @Email @Size(max = 160) String email,
        @NotBlank @Size(min = 10, max = 100) String password,
        @NotBlank @Size(max = 160) String fullName,
        @NotNull Role role) {
}
