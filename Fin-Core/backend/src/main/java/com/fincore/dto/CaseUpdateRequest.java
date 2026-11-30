package com.fincore.dto;

import com.fincore.domain.CaseStatus;
import jakarta.validation.constraints.Size;

public record CaseUpdateRequest(CaseStatus status, String assignedTo,
                                @Size(max = 1000) String notes, @Size(max = 1000) String resolution) {
}
