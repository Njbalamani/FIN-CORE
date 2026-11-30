package com.fincore.repository;

import com.fincore.domain.FinancialTransaction;
import com.fincore.domain.TransactionStatus;
import com.fincore.domain.TransactionType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FinancialTransactionRepository extends JpaRepository<FinancialTransaction, UUID> {
    Optional<FinancialTransaction> findByIdempotencyKey(String key);
    Optional<FinancialTransaction> findByReference(String reference);
    Optional<FinancialTransaction> findByOriginalTransaction_Id(UUID originalTransactionId);
    List<FinancialTransaction> findTop50ByOrderByCreatedAtDesc();

    @Query("select t from FinancialTransaction t where (t.sourceAccount.id = :accountId or t.targetAccount.id = :accountId) "
            + "and t.createdAt >= :from and t.createdAt < :to order by t.createdAt desc")
    List<FinancialTransaction> findStatement(@Param("accountId") UUID accountId, @Param("from") Instant from,
                                             @Param("to") Instant to);

    @Query("select t from FinancialTransaction t left join t.sourceAccount s left join s.customer sc left join sc.user su "
            + "left join t.targetAccount a left join a.customer ac left join ac.user au "
            + "where su.id = :userId or au.id = :userId order by t.createdAt desc")
    List<FinancialTransaction> findRecentByCustomerUserId(@Param("userId") UUID userId, Pageable pageable);

    @Query("select coalesce(sum(t.amount), 0) from FinancialTransaction t where t.type = :type and t.status = :status and t.createdAt >= :from and t.createdAt < :to")
    BigDecimal sumByTypeAndStatus(@Param("type") TransactionType type, @Param("status") TransactionStatus status,
                                  @Param("from") Instant from, @Param("to") Instant to);

    @Query("select coalesce(sum(t.amount), 0) from FinancialTransaction t where t.status = :status and t.createdAt >= :from and t.createdAt < :to")
    BigDecimal sumByStatus(@Param("status") TransactionStatus status, @Param("from") Instant from, @Param("to") Instant to);

    @Query("select coalesce(sum(t.amount), 0) from FinancialTransaction t where t.sourceAccount.id = :accountId and t.status = 'POSTED' and t.type <> com.fincore.domain.TransactionType.ADJUSTMENT and t.createdAt >= :from")
    BigDecimal outgoingSince(@Param("accountId") UUID accountId, @Param("from") Instant from);

    long countBySourceAccountIdAndCreatedAtAfter(UUID sourceAccountId, Instant from);

    long countBySourceAccountIdAndTargetAccountIdAndCreatedAtAfter(UUID sourceAccountId, UUID targetAccountId, Instant from);

    @Query("select t.type as type, coalesce(sum(t.amount), 0) as total from FinancialTransaction t where t.status = 'POSTED' and t.createdAt >= :from and t.createdAt < :to group by t.type")
    List<TransactionTypeTotal> totalsByType(@Param("from") Instant from, @Param("to") Instant to);

    @Query("select t.createdAt as createdAt, t.amount as amount from FinancialTransaction t where t.status = 'POSTED' and t.createdAt >= :from")
    List<MonthlyAmount> monthlyAmounts(@Param("from") Instant from);

    interface TransactionTypeTotal {
        TransactionType getType();
        BigDecimal getTotal();
    }

    interface MonthlyAmount {
        Instant getCreatedAt();
        BigDecimal getAmount();
    }
}
