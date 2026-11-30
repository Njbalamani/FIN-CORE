package com.fincore.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record TransactionRequest(
        @NotBlank @Size(max = 128) String idempotencyKey,
        @NotBlank String sourceAccountNumber,
        @NotBlank String targetAccountNumber,
        @NotNull @DecimalMin(value = "0.01") @Digits(integer = 19, fraction = 2) BigDecimal amount,
        @Size(max = 500) String description,
        @Size(max = 60) String category) {
}
