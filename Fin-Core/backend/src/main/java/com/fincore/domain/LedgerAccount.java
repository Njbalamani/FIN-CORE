package com.fincore.domain;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "ledger_accounts", uniqueConstraints = @UniqueConstraint(name = "uk_ledger_code", columnNames = "code"),
        indexes = @Index(name = "idx_ledger_type", columnList = "type"))
@Getter @Setter @NoArgsConstructor(access = AccessLevel.PROTECTED) @AllArgsConstructor @Builder
public class LedgerAccount extends AbstractEntity {
    @Column(name = "code", nullable = false, length = 64)
    private String code;

    @Column(name = "name", nullable = false, length = 160)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 30)
    private LedgerAccountType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "normal_balance", nullable = false, length = 10)
    private EntryDirection normalBalance;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "description", length = 500)
    private String description;
}
