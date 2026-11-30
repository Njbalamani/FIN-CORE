package com.fincore.repository;

import com.fincore.domain.RiskAssessment;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RiskAssessmentRepository extends JpaRepository<RiskAssessment, UUID> {
    Optional<RiskAssessment> findByTransactionId(UUID transactionId);
    List<RiskAssessment> findTop100ByOrderByCreatedAtDesc();
}
