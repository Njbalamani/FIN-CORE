package com.fincore.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "investigation_cases", uniqueConstraints = @UniqueConstraint(name = "uk_case_number", columnNames = "case_number"),
        indexes = @Index(name = "idx_case_status", columnList = "status"))
@Getter @Setter @NoArgsConstructor(access = AccessLevel.PROTECTED) @AllArgsConstructor @Builder
public class InvestigationCase extends AbstractEntity {
    @Column(name = "case_number", nullable = false, length = 30)
    private String caseNumber;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "risk_assessment_id", nullable = false)
    private RiskAssessment riskAssessment;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private CaseStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false, length = 20)
    private CasePriority priority;

    @Column(name = "assigned_to", length = 80)
    private String assignedTo;

    @Column(name = "opened_by", nullable = false, length = 80)
    private String openedBy;

    @Column(name = "opened_at", nullable = false)
    private Instant openedAt;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "resolution", length = 1000)
    private String resolution;

    @Column(name = "closed_at")
    private Instant closedAt;
}
