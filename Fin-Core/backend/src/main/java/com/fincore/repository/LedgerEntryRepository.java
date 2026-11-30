package com.fincore.repository;

import com.fincore.domain.LedgerEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {
    List<LedgerEntry> findByTransactionId(UUID transactionId);
    List<LedgerEntry> findByEntryDateBetweenOrderByEntryDateDesc(Instant from, Instant to);

    @Query("select coalesce(sum(e.amount), 0) from LedgerEntry e where e.direction = :direction and e.entryDate >= :from and e.entryDate < :to")
    BigDecimal sumByDirection(@Param("direction") com.fincore.domain.EntryDirection direction,
                              @Param("from") Instant from, @Param("to") Instant to);

    @Query("select coalesce(sum(e.amount), 0) from LedgerEntry e where e.ledgerAccount.id = :accountId and e.direction = :direction")
    BigDecimal sumByAccountAndDirection(@Param("accountId") UUID accountId, @Param("direction") com.fincore.domain.EntryDirection direction);

    @Query("select e.transaction.reference as reference, coalesce(sum(e.amount), 0) as total from LedgerEntry e where e.transaction is not null group by e.transaction.reference")
    List<LedgerBalance> totalsByTransaction();

    interface LedgerBalance {
        String getReference();
        BigDecimal getTotal();
    }
}
