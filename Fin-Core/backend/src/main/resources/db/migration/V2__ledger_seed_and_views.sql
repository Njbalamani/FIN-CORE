INSERT INTO ledger_accounts (id, code, name, type, normal_balance, currency, active, description, created_at, updated_at, version)
VALUES
    (gen_random_uuid(), 'GL-CASH-USD', 'Cash and Cash Equivalents (USD)', 'ASSET', 'DEBIT', 'USD', TRUE, 'Cash held on behalf of customers (sandbox)', NOW(), NOW(), 1),
    (gen_random_uuid(), 'GL-CUSTOMER-LIABILITIES', 'Customer Deposits Liability', 'LIABILITY', 'CREDIT', 'USD', TRUE, 'Aggregate customer deposit liabilities', NOW(), NOW(), 1),
    (GEN_RANDOM_UUID(), 'GL-FEES-INCOME', 'Fee Income', 'INCOME', 'CREDIT', 'USD', TRUE, 'Transaction fee income (sandbox)', NOW(), NOW(), 1),
    (GEN_RANDOM_UUID(), 'GL-RECON-ADJUSTMENTS', 'Reconciliation Adjustments', 'EXPENSE', 'DEBIT', 'USD', TRUE, 'Auditable reconciliation adjustment account', NOW(), NOW(), 1);

CREATE VIEW v_ledger_trial_balance AS
SELECT la.code,
       la.name,
       la.type,
       SUM(CASE WHEN le.direction = 'DEBIT' THEN le.amount ELSE 0 END) AS total_debits,
       SUM(CASE WHEN le.direction = 'CREDIT' THEN le.amount ELSE 0 END) AS total_credits
FROM ledger_accounts la
LEFT JOIN ledger_entries le ON le.ledger_account_id = la.id
GROUP BY la.code, la.name, la.type;

CREATE VIEW v_daily_transaction_volume AS
SELECT CAST(created_at AS DATE) AS business_date,
       type,
       status,
       COUNT(*) AS transaction_count,
       SUM(amount) AS total_amount
FROM financial_transactions
GROUP BY CAST(created_at AS DATE), type, status;
