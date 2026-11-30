package com.fincore.repository;

import com.fincore.domain.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    Optional<Payment> findByReference(String reference);
    Optional<Payment> findByIdempotencyKey(String key);
    Optional<Payment> findByTransactionId(UUID transactionId);
    List<Payment> findTop50ByOrderByCreatedAtDesc();
    List<Payment> findTop50ByInitiatedByIdOrderByCreatedAtDesc(UUID initiatedById);
}
