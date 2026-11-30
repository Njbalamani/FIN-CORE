package com.fincore.domain;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "risk_assessments", indexes = {@Index(name = "idx_risk_tx", columnList = "transaction_id"),
        @Index(name = "idx_risk_level", columnList = "level")})
@Getter @Setter @NoArgsConstructor(access = AccessLevel.PROTECTED) @AllArgsConstructor @Builder
public class RiskAssessment extends AbstractEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transaction_id", nullable = false)
    private FinancialTransaction transaction;

    @Column(name = "score", nullable = false)
    private int score;

    @Enumerated(EnumType.STRING)
    @Column(name = "level", nullable = false, length = 20)
    private RiskLevel level;

    @Column(name = "indicators", columnDefinition = "TEXT")
    private String indicators;

    @Column(name = "model_version", nullable = false, length = 30)
    private String modelVersion;

    @Column(name = "reviewed_by", length = 80)
    private String reviewedBy;

    @Column(name = "reviewed_at")
    private java.time.Instant reviewedAt;

    @Column(name = "review_notes", length = 1000)
    private String reviewNotes;
}
