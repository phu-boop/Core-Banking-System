package com.banking.platform.transfer.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record RetailTransferRecord(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID transferId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID transactionId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) RetailTransferType operationType,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID sourceAccountId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID destinationAccountId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID processingBranchId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal amount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String currency,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) TransferStatus status,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID ledgerJournalId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String correlationId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant createdAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant updatedAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String failureCode) {

    public RetailTransferRecord(
            UUID transferId,
            UUID transactionId,
            RetailTransferType operationType,
            UUID sourceAccountId,
            UUID destinationAccountId,
            UUID processingBranchId,
            BigDecimal amount,
            String currency,
            TransferStatus status,
            UUID ledgerJournalId,
            String correlationId,
            Instant createdAt,
            Instant updatedAt) {
        this(transferId, transactionId, operationType, sourceAccountId, destinationAccountId,
                processingBranchId, amount, currency, status, ledgerJournalId, correlationId,
                createdAt, updatedAt, null);
    }
}
