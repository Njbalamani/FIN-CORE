package com.fincore.repository;

import com.fincore.domain.TransactionReference;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface TransactionReferenceRepository extends JpaRepository<TransactionReference, UUID> {
    Optional<TransactionReference> findByReference(String reference);
}
