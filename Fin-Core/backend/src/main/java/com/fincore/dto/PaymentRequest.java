package com.fincore.dto;

import com.fincore.domain.PaymentMethod;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record PaymentRequest(
        @NotBlank @Size(max = 128) String idempotencyKey,
        @NotBlank String sourceAccountNumber,
        @NotBlank String targetAccountNumber,
        @NotNull @DecimalMin(value = "0.01") @Digits(integer = 19, fraction = 2) BigDecimal amount,
        @NotNull PaymentMethod method,
        @Size(max = 500) String description) {
}
