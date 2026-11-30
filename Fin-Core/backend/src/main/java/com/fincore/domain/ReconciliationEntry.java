package com.fincore.domain;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "reconciliation_entries", indexes = {
        @Index(name = "idx_recon_entry_parent", columnList = "reconciliation_id"),
        @Index(name = "idx_recon_entry_status", columnList = "status")})
@Getter @Setter @NoArgsConstructor(access = AccessLevel.PROTECTED) @AllArgsConstructor @Builder
public class ReconciliationEntry extends AbstractEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reconciliation_id", nullable = false)
    private Reconciliation reconciliation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ledger_entry_id")
    private LedgerEntry ledgerEntry;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private ReconciliationEntryStatus status;

    @Column(name = "external_reference", length = 80)
    private String externalReference;

    @Column(name = "amount", nullable = false, precision = 21, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "direction", nullable = false, length = 10)
    private EntryDirection direction;

    @Column(name = "discrepancy_amount", nullable = false, precision = 21, scale = 2)
    private BigDecimal discrepancyAmount;

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "matched_at")
    private Instant matchedAt;
}
