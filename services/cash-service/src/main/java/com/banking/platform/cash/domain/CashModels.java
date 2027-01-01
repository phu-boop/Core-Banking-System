package com.banking.platform.cash.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class CashModels {
    private CashModels() {}

    public record CashDrawer(
            UUID drawerId,
            UUID branchId,
            UUID glAccountId,
            String currency,
            String status) {}

    public record CashTransactionRecord(
            UUID transactionId,
            String operationKey,
            UUID branchId,
            UUID drawerId,
            UUID accountId,
            String maskedAccountNumber,
            CashTransactionType type,
            BigDecimal amount,
            String currency,
            CashTransactionStatus status,
            UUID makerUserId,
            UUID checkerUserId,
            UUID ledgerJournalId,
            String referenceNote,
            String rejectionReason,
            String correlationId,
            Instant createdAt,
            Instant updatedAt,
            Instant postedAt,
            UUID receiptId) {}

    public record CashReceiptRecord(
            UUID receiptId,
            String receiptNumber,
            UUID transactionId,
            UUID branchId,
            int reprintCount,
            String snapshotJson,
            Instant issuedAt,
            boolean copy) {}

    public record CashPageResponse(
            List<CashTransactionRecord> items,
            int page,
            int size,
            long totalElements) {}

    public record CreateCashRequest(
            UUID branchId,
            UUID accountId,
            BigDecimal amount,
            String currency,
            String referenceNote) {}

    public record CashDecisionRequest(
            String decision,
            String reason) {}
}
