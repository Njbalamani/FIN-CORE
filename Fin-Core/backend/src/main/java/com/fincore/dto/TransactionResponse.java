package com.fincore.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record TransactionResponse(UUID id, String reference, String type, String status, BigDecimal amount,
                                  BigDecimal fee, String currency, String description,
                                  String sourceAccountNumber, String targetAccountNumber,
                                  Instant createdAt, Instant postedAt, String failureReason) {
}
