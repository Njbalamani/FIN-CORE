package com.fincore.dto;

import jakarta.validation.constraints.*;
import java.time.Instant;

public record ReconciliationRequest(
        @NotNull Instant from,
        @NotNull Instant to,
        @Size(max = 1000) String notes) {
}
