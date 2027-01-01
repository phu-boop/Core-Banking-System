package com.banking.platform.cash.integration;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public interface LedgerPostingClient {
    PostedJournal postJournal(JournalCommand command, String actor, String correlationId);

    PostedJournal findByOperationKey(String operationKey, String correlationId);

    record JournalCommand(
            UUID transactionId,
            String operationKey,
            String currency,
            List<JournalLine> entries,
            boolean enforceSufficientFunds) {}

    record JournalLine(UUID accountId, String side, BigDecimal amount) {}

    record PostedJournal(UUID journalId, UUID transactionId, String status, OffsetDateTime postedAt) {}

    class LedgerRejectedException extends RuntimeException {
        private final String detail;
        public LedgerRejectedException(String detail) {
            super(detail);
            this.detail = detail;
        }
        public String detail() { return detail; }
    }

    class LedgerOutcomeUnknownException extends RuntimeException {
        public LedgerOutcomeUnknownException(String message, Throwable cause) { super(message, cause); }
    }
}
