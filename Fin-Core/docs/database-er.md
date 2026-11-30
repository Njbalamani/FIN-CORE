# Database ER diagram

The schema is defined by Flyway migrations `V1__initial_schema.sql` and `V2__ledger_seed_and_views.sql`. There are 15 logical models in the diagram below. `AccountType` is a Java enum (`SAVINGS`, `CURRENT`, `BUSINESS`) stored in `bank_accounts.account_type` as `VARCHAR(30)` with a `CHECK` constraint. It is shown as a logical entity for completeness, not as a physical table.

```mermaid
erDiagram
    USER {
        UUID id PK
        VARCHAR username UK
        VARCHAR email UK
        VARCHAR password_hash
        VARCHAR full_name
        VARCHAR role
        BOOLEAN enabled
        BOOLEAN locked
        TIMESTAMPTZ created_at
    }

    CUSTOMER {
        UUID id PK
        VARCHAR customer_code UK
        UUID user_id UK
        VARCHAR first_name
        VARCHAR last_name
        VARCHAR email
        VARCHAR kyc_status
        VARCHAR verification_status
        VARCHAR risk_tier
    }

    ACCOUNT_TYPE {
        VARCHAR code PK
    }

    BANK_ACCOUNT {
        UUID id PK
        VARCHAR account_number UK
        VARCHAR account_type
        UUID customer_id FK
        VARCHAR currency
        NUMERIC balance
        NUMERIC available_balance
        VARCHAR status
        NUMERIC daily_limit
        NUMERIC monthly_limit
        VARCHAR branch_code
    }

    FINANCIAL_TRANSACTION {
        UUID id PK
        VARCHAR reference UK
        VARCHAR idempotency_key UK
        UUID source_account_id FK
        UUID target_account_id FK
        VARCHAR type
        VARCHAR status
        NUMERIC amount
        NUMERIC fee
        VARCHAR currency
        UUID initiated_by FK
        TIMESTAMPTZ posted_at
    }

    LEDGER_ACCOUNT {
        UUID id PK
        VARCHAR code UK
        VARCHAR name
        VARCHAR type
        VARCHAR normal_balance
        VARCHAR currency
        BOOLEAN active
    }

    LEDGER_ENTRY {
        UUID id PK
        UUID transaction_id FK
        UUID ledger_account_id FK
        VARCHAR direction
        NUMERIC amount
        VARCHAR currency
        TIMESTAMPTZ entry_date
    }

    PAYMENT {
        UUID id PK
        VARCHAR reference UK
        UUID transaction_id UK
        NUMERIC amount
        VARCHAR currency
        VARCHAR method
        VARCHAR status
        VARCHAR provider
        VARCHAR provider_reference
        VARCHAR idempotency_key UK
        UUID initiated_by FK
    }

    TRANSACTION_REFERENCE {
        UUID id PK
        VARCHAR reference UK
        VARCHAR entity_type
        UUID entity_id
    }

    RECONCILIATION {
        UUID id PK
        TIMESTAMPTZ period_start
        TIMESTAMPTZ period_end
        VARCHAR status
        VARCHAR created_by
        INTEGER matched_count
        INTEGER unmatched_count
        TIMESTAMPTZ completed_at
    }

    RECONCILIATION_ENTRY {
        UUID id PK
        UUID reconciliation_id FK
        UUID ledger_entry_id FK
        VARCHAR status
        VARCHAR external_reference
        NUMERIC amount
        VARCHAR direction
        NUMERIC discrepancy_amount
    }

    RISK_ASSESSMENT {
        UUID id PK
        UUID transaction_id FK
        INTEGER score
        VARCHAR level
        VARCHAR indicators
        VARCHAR model_version
        VARCHAR reviewed_by
    }

    INVESTIGATION_CASE {
        UUID id PK
        VARCHAR case_number UK
        UUID risk_assessment_id FK
        VARCHAR status
        VARCHAR priority
        VARCHAR assigned_to
        VARCHAR opened_by
        TIMESTAMPTZ closed_at
    }

    NOTIFICATION {
        UUID id PK
        UUID user_id FK
        VARCHAR type
        VARCHAR channel
        VARCHAR status
        VARCHAR title
        VARCHAR message
        VARCHAR reference
        BOOLEAN read_flag
    }

    AUDIT_LOG {
        UUID id PK
        UUID actor_id
        VARCHAR actor_username
        VARCHAR action
        VARCHAR entity_type
        VARCHAR entity_id
        TEXT details
        VARCHAR outcome
        TIMESTAMPTZ created_at
    }

    USER ||--o| CUSTOMER : "optional profile"
    CUSTOMER ||--o{ BANK_ACCOUNT : owns
    ACCOUNT_TYPE ||--o{ BANK_ACCOUNT : "classifies, enum only"
    BANK_ACCOUNT ||--o{ FINANCIAL_TRANSACTION : "source for"
    BANK_ACCOUNT ||--o{ FINANCIAL_TRANSACTION : "target for"
    USER |o--o{ FINANCIAL_TRANSACTION : initiates
    FINANCIAL_TRANSACTION ||--o{ LEDGER_ENTRY : posts
    LEDGER_ACCOUNT ||--o{ LEDGER_ENTRY : "records debits/credits"
    FINANCIAL_TRANSACTION ||--o| PAYMENT : "settled by"
    USER |o--o{ PAYMENT : initiates
    FINANCIAL_TRANSACTION ||--o{ TRANSACTION_REFERENCE : "referenced by"
    RECONCILIATION ||--o{ RECONCILIATION_ENTRY : contains
    LEDGER_ENTRY |o--o{ RECONCILIATION_ENTRY : "compared in"
    FINANCIAL_TRANSACTION ||--o| RISK_ASSESSMENT : "assessed by"
    RISK_ASSESSMENT ||--o| INVESTIGATION_CASE : "may escalate to"
    USER ||--o{ NOTIFICATION : receives
    USER |o--o{ AUDIT_LOG : "actor, logical link"
    FINANCIAL_TRANSACTION |o--o{ AUDIT_LOG : "entity, logical link"
```

## Key relationships

- A `User` may have one `Customer` profile; a customer profile belongs to at most one user.
- A `Customer` owns zero or more `BankAccount` rows.
- A `FinancialTransaction` optionally references a source and target `BankAccount`; all three transaction types (deposit, withdrawal, transfer/payment) use these fields differently.
- Each `FinancialTransaction` has balanced `LedgerEntry` rows against `LedgerAccount` rows.
- A `Payment` has exactly one linked `FinancialTransaction` with the same idempotency key.
- `TransactionReference.entity_type`/`entity_id` is a generic reference index; current code writes `FinancialTransaction` values.
- A `Reconciliation` groups `ReconciliationEntry` rows, each optionally linked to a `LedgerEntry`.
- A `RiskAssessment` belongs to one transaction and may have one `InvestigationCase`.
- `Notification` rows belong to a user. `AuditLog.actor_id` is not a foreign key; audit details store actor usernames and entity ids as text so records can outlive entity changes.

## Money precision

- All monetary columns use PostgreSQL `NUMERIC(21,2)`; Java uses `BigDecimal` and never `double`/`float`.
- `MoneyUtil.money` normalizes values to two decimal places with `HALF_UP`.
- `CHECK` constraints require `amount > 0`, `fee >= 0`, non-negative account balances, and `monthly_limit >= daily_limit`.
- Ledger balance checks compare debit and credit sums at two-decimal precision before entries are saved.
- Currency is stored per row (`VARCHAR(3)`, default `USD`); transfers require matching source/target currencies.
- Views `v_ledger_trial_balance` and `v_daily_transaction_volume` aggregate ledger entries and transaction volume without applying rounding beyond the stored two-decimal values.
