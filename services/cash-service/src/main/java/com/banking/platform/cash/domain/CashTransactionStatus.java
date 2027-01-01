package com.banking.platform.cash.domain;

public enum CashTransactionStatus {
    PENDING_APPROVAL,
    REJECTED,
    PROCESSING,
    UNKNOWN,
    POSTED,
    FAILED
}
