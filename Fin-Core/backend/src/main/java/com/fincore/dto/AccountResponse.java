package com.fincore.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record AccountResponse(UUID id, String accountNumber, String accountType, String status, String currency,
                              BigDecimal balance, BigDecimal availableBalance, BigDecimal dailyLimit,
                              BigDecimal monthlyLimit, String branchCode, Instant openedAt, String customerCode) {
}
