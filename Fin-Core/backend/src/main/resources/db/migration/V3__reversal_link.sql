ALTER TABLE financial_transactions ADD COLUMN original_transaction_id UUID;
ALTER TABLE financial_transactions ADD CONSTRAINT uk_tx_original_reversal UNIQUE (original_transaction_id);
ALTER TABLE financial_transactions ADD CONSTRAINT fk_tx_original_reversal
    FOREIGN KEY (original_transaction_id) REFERENCES financial_transactions(id);
