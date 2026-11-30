CREATE TABLE users (
    id UUID PRIMARY KEY,
    username VARCHAR(80) NOT NULL CONSTRAINT uk_users_username UNIQUE,
    email VARCHAR(160) NOT NULL CONSTRAINT uk_users_email UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(160) NOT NULL,
    role VARCHAR(40) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    locked BOOLEAN NOT NULL DEFAULT FALSE,
    mfa_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    last_login_at TIMESTAMPTZ,
    failed_login_attempts INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL,
    CONSTRAINT chk_user_role CHECK (role IN ('SUPER_ADMIN','BANK_ADMIN','BRANCH_MANAGER','FINANCIAL_OFFICER','CUSTOMER','AUDITOR'))
);

CREATE TABLE customers (
    id UUID PRIMARY KEY,
    customer_code VARCHAR(24) NOT NULL CONSTRAINT uk_customers_code UNIQUE,
    user_id UUID UNIQUE CONSTRAINT fk_customers_user REFERENCES users(id),
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100) NOT NULL,
    email VARCHAR(160) NOT NULL,
    phone VARCHAR(40),
    address_line VARCHAR(255),
    city VARCHAR(100),
    country VARCHAR(100),
    kyc_status VARCHAR(30) NOT NULL,
    verification_status VARCHAR(30) NOT NULL,
    risk_tier VARCHAR(20) NOT NULL DEFAULT 'STANDARD',
    verified_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL
);
CREATE INDEX idx_customers_email ON customers(email);

CREATE TABLE bank_accounts (
    id UUID PRIMARY KEY,
    account_number VARCHAR(24) NOT NULL CONSTRAINT uk_accounts_number UNIQUE,
    account_type VARCHAR(30) NOT NULL,
    customer_id UUID NOT NULL CONSTRAINT fk_accounts_customer REFERENCES customers(id),
    currency VARCHAR(3) NOT NULL DEFAULT 'USD',
    balance NUMERIC(21,2) NOT NULL DEFAULT 0,
    available_balance NUMERIC(21,2) NOT NULL DEFAULT 0,
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    daily_limit NUMERIC(21,2) NOT NULL,
    monthly_limit NUMERIC(21,2) NOT NULL,
    branch_code VARCHAR(20) NOT NULL,
    opened_at TIMESTAMPTZ NOT NULL,
    closed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL,
    CONSTRAINT chk_account_type CHECK (account_type IN ('SAVINGS','CURRENT','BUSINESS')),
    CONSTRAINT chk_account_status CHECK (status IN ('ACTIVE','FROZEN','CLOSED')),
    CONSTRAINT chk_account_balance_non_negative CHECK (balance >= 0),
    CONSTRAINT chk_account_limits CHECK (daily_limit > 0 AND monthly_limit >= daily_limit)
);
CREATE INDEX idx_accounts_customer ON bank_accounts(customer_id);
CREATE INDEX idx_accounts_status ON bank_accounts(status);

CREATE TABLE financial_transactions (
    id UUID PRIMARY KEY,
    reference VARCHAR(40) NOT NULL CONSTRAINT uk_tx_reference UNIQUE,
    idempotency_key VARCHAR(128) NOT NULL CONSTRAINT uk_tx_idempotency UNIQUE,
    source_account_id UUID REFERENCES bank_accounts(id),
    target_account_id UUID REFERENCES bank_accounts(id),
    type VARCHAR(30) NOT NULL,
    status VARCHAR(30) NOT NULL,
    amount NUMERIC(21,2) NOT NULL,
    fee NUMERIC(21,2) NOT NULL DEFAULT 0,
    currency VARCHAR(3) NOT NULL DEFAULT 'USD',
    description VARCHAR(500),
    category VARCHAR(60),
    initiated_by UUID REFERENCES users(id),
    posted_at TIMESTAMPTZ,
    failure_reason VARCHAR(500),
    external_reference VARCHAR(80),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL,
    CONSTRAINT chk_tx_type CHECK (type IN ('DEPOSIT','WITHDRAWAL','TRANSFER','PAYMENT','ADJUSTMENT')),
    CONSTRAINT chk_tx_status CHECK (status IN ('PENDING','POSTED','FAILED','REVERSED')),
    CONSTRAINT chk_tx_amount CHECK (amount > 0 AND fee >= 0)
);
CREATE INDEX idx_tx_source ON financial_transactions(source_account_id);
CREATE INDEX idx_tx_target ON financial_transactions(target_account_id);
CREATE INDEX idx_tx_status_type ON financial_transactions(status, type);
CREATE INDEX idx_tx_created ON financial_transactions(created_at);

CREATE TABLE ledger_accounts (
    id UUID PRIMARY KEY,
    code VARCHAR(64) NOT NULL CONSTRAINT uk_ledger_code UNIQUE,
    name VARCHAR(160) NOT NULL,
    type VARCHAR(30) NOT NULL,
    normal_balance VARCHAR(10) NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'USD',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    description VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL,
    CONSTRAINT chk_ledger_type CHECK (type IN ('ASSET','LIABILITY','EQUITY','INCOME','EXPENSE')),
    CONSTRAINT chk_ledger_direction CHECK (normal_balance IN ('DEBIT','CREDIT'))
);
CREATE INDEX idx_ledger_type ON ledger_accounts(type);

CREATE TABLE ledger_entries (
    id UUID PRIMARY KEY,
    transaction_id UUID REFERENCES financial_transactions(id),
    ledger_account_id UUID NOT NULL CONSTRAINT fk_entries_ledger REFERENCES ledger_accounts(id),
    direction VARCHAR(10) NOT NULL,
    amount NUMERIC(21,2) NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'USD',
    entry_date TIMESTAMPTZ NOT NULL,
    description VARCHAR(500),
    external_reference VARCHAR(80),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL,
    CONSTRAINT chk_entry_direction CHECK (direction IN ('DEBIT','CREDIT')),
    CONSTRAINT chk_entry_amount CHECK (amount > 0)
);
CREATE INDEX idx_entries_tx ON ledger_entries(transaction_id);
CREATE INDEX idx_entries_account ON ledger_entries(ledger_account_id);
CREATE INDEX idx_entries_date ON ledger_entries(entry_date);

CREATE TABLE payments (
    id UUID PRIMARY KEY,
    reference VARCHAR(40) NOT NULL CONSTRAINT uk_payment_reference UNIQUE,
    transaction_id UUID NOT NULL UNIQUE CONSTRAINT fk_payment_tx REFERENCES financial_transactions(id),
    amount NUMERIC(21,2) NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'USD',
    method VARCHAR(30) NOT NULL,
    status VARCHAR(30) NOT NULL,
    provider VARCHAR(60) NOT NULL,
    provider_reference VARCHAR(80),
    failure_reason VARCHAR(500),
    idempotency_key VARCHAR(128) NOT NULL CONSTRAINT uk_payment_idempotency UNIQUE,
    initiated_by UUID REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL,
    CONSTRAINT chk_payment_status CHECK (status IN ('INITIATED','PROCESSING','COMPLETED','FAILED','REFUNDED')),
    CONSTRAINT chk_payment_method CHECK (method IN ('BANK_TRANSFER','CARD','DIRECT_DEBIT','WALLET'))
);
CREATE INDEX idx_payment_status ON payments(status);

CREATE TABLE transaction_references (
    id UUID PRIMARY KEY,
    reference VARCHAR(40) NOT NULL CONSTRAINT uk_ref_value UNIQUE,
    entity_type VARCHAR(40) NOT NULL,
    entity_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL
);
CREATE INDEX idx_ref_entity ON transaction_references(entity_type, entity_id);

CREATE TABLE reconciliations (
    id UUID PRIMARY KEY,
    period_start TIMESTAMPTZ NOT NULL,
    period_end TIMESTAMPTZ NOT NULL,
    status VARCHAR(30) NOT NULL,
    created_by VARCHAR(80) NOT NULL,
    notes VARCHAR(1000),
    matched_count INTEGER NOT NULL DEFAULT 0,
    unmatched_count INTEGER NOT NULL DEFAULT 0,
    completed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL,
    CONSTRAINT chk_recon_status CHECK (status IN ('IN_PROGRESS','COMPLETED','DISCREPANCY','ADJUSTED'))
);
CREATE INDEX idx_recon_period ON reconciliations(period_start, period_end);

CREATE TABLE reconciliation_entries (
    id UUID PRIMARY KEY,
    reconciliation_id UUID NOT NULL CONSTRAINT fk_recon_entries_parent REFERENCES reconciliations(id),
    ledger_entry_id UUID REFERENCES ledger_entries(id),
    status VARCHAR(30) NOT NULL,
    external_reference VARCHAR(80),
    amount NUMERIC(21,2) NOT NULL,
    direction VARCHAR(10) NOT NULL,
    discrepancy_amount NUMERIC(21,2) NOT NULL DEFAULT 0,
    notes VARCHAR(500),
    matched_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL,
    CONSTRAINT chk_recon_entry_status CHECK (status IN ('MATCHED','UNMATCHED','ADJUSTED'))
);
CREATE INDEX idx_recon_entry_parent ON reconciliation_entries(reconciliation_id);
CREATE INDEX idx_recon_entry_status ON reconciliation_entries(status);

CREATE TABLE risk_assessments (
    id UUID PRIMARY KEY,
    transaction_id UUID NOT NULL CONSTRAINT fk_risk_tx REFERENCES financial_transactions(id),
    score INTEGER NOT NULL,
    level VARCHAR(20) NOT NULL,
    indicators TEXT,
    model_version VARCHAR(30) NOT NULL,
    reviewed_by VARCHAR(80),
    reviewed_at TIMESTAMPTZ,
    review_notes VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL,
    CONSTRAINT chk_risk_level CHECK (level IN ('LOW','MEDIUM','HIGH'))
);
CREATE INDEX idx_risk_tx ON risk_assessments(transaction_id);
CREATE INDEX idx_risk_level ON risk_assessments(level);

CREATE TABLE investigation_cases (
    id UUID PRIMARY KEY,
    case_number VARCHAR(30) NOT NULL CONSTRAINT uk_case_number UNIQUE,
    risk_assessment_id UUID NOT NULL CONSTRAINT fk_case_risk REFERENCES risk_assessments(id),
    status VARCHAR(30) NOT NULL,
    priority VARCHAR(20) NOT NULL,
    assigned_to VARCHAR(80),
    opened_by VARCHAR(80) NOT NULL,
    opened_at TIMESTAMPTZ NOT NULL,
    notes TEXT,
    resolution VARCHAR(1000),
    closed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL,
    CONSTRAINT chk_case_status CHECK (status IN ('OPEN','IN_REVIEW','RESOLVED','CLOSED')),
    CONSTRAINT chk_case_priority CHECK (priority IN ('LOW','MEDIUM','HIGH'))
);
CREATE INDEX idx_case_status ON investigation_cases(status);

CREATE TABLE notifications (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL CONSTRAINT fk_notification_user REFERENCES users(id),
    type VARCHAR(30) NOT NULL,
    channel VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL,
    title VARCHAR(160) NOT NULL,
    message VARCHAR(1000) NOT NULL,
    reference VARCHAR(80),
    read_flag BOOLEAN NOT NULL DEFAULT FALSE,
    sent_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL,
    CONSTRAINT chk_notification_type CHECK (type IN ('TRANSACTION','ACCOUNT_ALERT','PAYMENT_STATUS','SECURITY_ALERT','RECONCILIATION','RISK_ALERT')),
    CONSTRAINT chk_notification_channel CHECK (channel IN ('IN_APP','EMAIL','BOTH')),
    CONSTRAINT chk_notification_status CHECK (status IN ('PENDING','SENT','FAILED'))
);
CREATE INDEX idx_notification_user ON notifications(user_id);
CREATE INDEX idx_notification_read ON notifications(read_flag);

CREATE TABLE audit_logs (
    id UUID PRIMARY KEY,
    actor_id UUID,
    actor_username VARCHAR(80),
    action VARCHAR(100) NOT NULL,
    entity_type VARCHAR(60) NOT NULL,
    entity_id VARCHAR(80),
    details TEXT,
    ip_address VARCHAR(64),
    user_agent VARCHAR(300),
    outcome VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL
);
CREATE INDEX idx_audit_actor ON audit_logs(actor_id);
CREATE INDEX idx_audit_created ON audit_logs(created_at);
CREATE INDEX idx_audit_entity ON audit_logs(entity_type, entity_id);
