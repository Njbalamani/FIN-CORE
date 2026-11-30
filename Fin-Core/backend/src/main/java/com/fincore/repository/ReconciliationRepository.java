package com.fincore.repository;

import com.fincore.domain.Reconciliation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface ReconciliationRepository extends JpaRepository<Reconciliation, UUID> {
    List<Reconciliation> findTop50ByOrderByCreatedAtDesc();
}
