package com.fincore.repository;

import com.fincore.domain.ReconciliationEntry;
import com.fincore.domain.ReconciliationEntryStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface ReconciliationEntryRepository extends JpaRepository<ReconciliationEntry, UUID> {
    List<ReconciliationEntry> findByReconciliationId(UUID reconciliationId);
    List<ReconciliationEntry> findByStatus(ReconciliationEntryStatus status);
}
