package com.fincore.domain;

import jakarta.persistence.*;
import lombok.*;

import java.util.UUID;

@Entity
@Table(name = "transaction_references", uniqueConstraints = @UniqueConstraint(name = "uk_ref_value", columnNames = "reference"),
        indexes = @Index(name = "idx_ref_entity", columnList = "entity_type, entity_id"))
@Getter @Setter @NoArgsConstructor(access = AccessLevel.PROTECTED) @AllArgsConstructor @Builder
public class TransactionReference extends AbstractEntity {
    @Column(name = "reference", nullable = false, length = 40)
    private String reference;

    @Column(name = "entity_type", nullable = false, length = 40)
    private String entityType;

    @Column(name = "entity_id", nullable = false)
    private UUID entityId;
}
