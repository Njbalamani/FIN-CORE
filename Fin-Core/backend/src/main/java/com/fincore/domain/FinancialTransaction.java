package com.fincore.domain;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "financial_transactions", uniqueConstraints = {
        @UniqueConstraint(name = "uk_tx_reference", columnNames = "reference"),
        @UniqueConstraint(name = "uk_tx_idempotency", columnNames = "idempotency_key"),
        @UniqueConstraint(name = "uk_tx_original_reversal", columnNames = "original_transaction_id")},
        indexes = {@Index(name = "idx_tx_source", columnList = "source_account_id"),
                @Index(name = "idx_tx_target", columnList = "target_account_id"),
                @Index(name = "idx_tx_status_type", columnList = "status, type"),
                @Index(name = "idx_tx_created", columnList = "created_at")})
@Getter @Setter @NoArgsConstructor(access = AccessLevel.PROTECTED) @AllArgsConstructor @Builder
public class FinancialTransaction extends AbstractEntity {
    @Column(name = "reference", nullable = false, length = 40)
    private String reference;

    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "original_transaction_id")
    private FinancialTransaction originalTransaction;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_account_id")
    private BankAccount sourceAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "target_account_id")
    private BankAccount targetAccount;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 30)
    private TransactionType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private TransactionStatus status;

    @Column(name = "amount", nullable = false, precision = 21, scale = 2)
    private BigDecimal amount;

    @Column(name = "fee", nullable = false, precision = 21, scale = 2)
    private BigDecimal fee;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "category", length = 60)
    private String category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "initiated_by")
    private User initiatedBy;

    @Column(name = "posted_at")
    private Instant postedAt;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "external_reference", length = 80)
    private String externalReference;
}
