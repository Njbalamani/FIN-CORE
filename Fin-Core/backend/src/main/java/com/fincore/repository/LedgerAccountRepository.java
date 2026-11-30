package com.fincore.repository;

import com.fincore.domain.LedgerAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LedgerAccountRepository extends JpaRepository<LedgerAccount, UUID> {
    Optional<LedgerAccount> findByCode(String code);
    List<LedgerAccount> findAllByActiveTrueOrderByCode();
}
