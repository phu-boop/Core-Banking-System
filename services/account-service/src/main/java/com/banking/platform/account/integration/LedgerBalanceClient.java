package com.banking.platform.account.integration;

import java.util.UUID;

public interface LedgerBalanceClient {
    LedgerBalance getBalance(UUID accountId, String correlationId);

    class LedgerBalanceUnavailableException extends RuntimeException {
        public LedgerBalanceUnavailableException(Throwable cause) {
            super("Ledger Service could not provide a valid account balance", cause);
        }
    }
}
