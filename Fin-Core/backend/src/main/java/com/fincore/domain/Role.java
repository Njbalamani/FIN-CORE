package com.fincore.domain;

public enum Role {
    SUPER_ADMIN,
    BANK_ADMIN,
    BRANCH_MANAGER,
    FINANCIAL_OFFICER,
    CUSTOMER,
    AUDITOR;

    public String authority() {
        return "ROLE_" + name();
    }
}
