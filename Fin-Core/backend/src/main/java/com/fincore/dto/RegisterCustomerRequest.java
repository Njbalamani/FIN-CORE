package com.fincore.dto;

import jakarta.validation.constraints.*;

public record RegisterCustomerRequest(
        @NotBlank @Size(max = 80) String username,
        @NotBlank @Email @Size(max = 160) String email,
        @NotBlank @Size(min = 10, max = 100) String password,
        @NotBlank @Size(max = 160) String fullName,
        @NotBlank @Size(max = 100) String firstName,
        @NotBlank @Size(max = 100) String lastName,
        @Pattern(regexp = "\\+?[0-9 -]{7,40}", message = "Invalid phone number") String phone,
        @Size(max = 255) String addressLine,
        @Size(max = 100) String city,
        @Size(max = 100) String country) {
}
