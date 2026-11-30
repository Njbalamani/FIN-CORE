package com.fincore.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentResponse(UUID id, String reference, String status, String method, BigDecimal amount,
                              String currency, String provider, String providerReference, String failureReason,
                              String transactionReference, Instant createdAt) {
}
