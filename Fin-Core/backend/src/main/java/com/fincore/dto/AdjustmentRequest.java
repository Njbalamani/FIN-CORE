package com.fincore.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record AdjustmentRequest(
        @NotNull @DecimalMin(value = "0.01") @Digits(integer = 19, fraction = 2) BigDecimal amount,
        @NotBlank @Size(max = 500) String notes) {
}
