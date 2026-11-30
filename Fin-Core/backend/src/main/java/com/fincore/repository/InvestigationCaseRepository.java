package com.fincore.repository;

import com.fincore.domain.InvestigationCase;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvestigationCaseRepository extends JpaRepository<InvestigationCase, UUID> {
    List<InvestigationCase> findByOrderByCreatedAtDesc();
    Optional<InvestigationCase> findByCaseNumber(String caseNumber);
}
