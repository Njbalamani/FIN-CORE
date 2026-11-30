package com.fincore.dto;

import com.fincore.domain.AccountType;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.UUID;

public record CreateAccountRequest(
        @NotNull UUID customerId,
        @NotNull AccountType accountType,
        @NotBlank @Size(max = 20) String branchCode,
        @NotNull @DecimalMin(value = "1.00") @Digits(integer = 19, fraction = 2) BigDecimal dailyLimit,
        @NotNull @DecimalMin(value = "1.00") @Digits(integer = 19, fraction = 2) BigDecimal monthlyLimit) {
}
