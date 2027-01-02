package com.banking.platform.transfer.integration;

import java.util.UUID;

public interface LedgerExecutionClient {
    /** Fails fast before any financial state transition if the service identity is unusable. */
    default void verifyServiceIdentity() {}

    UUID postInternalJournal(UUID transactionId, UUID sourceAccountId,
                              UUID destinationAccountId, java.math.BigDecimal amount,
                              String operationKey, String correlationId);

    default UUID postInternalJournalWithFee(UUID transactionId, UUID sourceAccountId,
                                            UUID destinationAccountId, UUID feeGlAccountId,
                                            java.math.BigDecimal amount, java.math.BigDecimal feeAmount,
                                            String operationKey, String correlationId) {
        return postInternalJournal(transactionId, sourceAccountId, destinationAccountId, amount, operationKey, correlationId);
    }

    LedgerOperationResponse getByOperationKey(String operationKey);

    record LedgerOperationResponse(UUID journalId, String status) {}
}
