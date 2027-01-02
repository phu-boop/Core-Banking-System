package com.banking.platform.transfer.application.port.out;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ScheduledTransferRepository {
    List<ScheduledTransferItem> findByOwner(String ownerSubject);

    Optional<ScheduledTransferItem> findByIdAndOwner(UUID scheduleId, String ownerSubject);

    void insert(ScheduledTransferItem item);

    int updateStatus(UUID scheduleId, String ownerSubject, String status, Instant updatedAt);

    Optional<ScheduledTransferItem> claimNextDue(LocalDate today, Instant now, Instant leaseUntil);

    void markExecutionSucceeded(
            UUID scheduleId,
            String nextStatus,
            LocalDate nextRunDate,
            UUID transferId,
            Instant executedAt);

    void markExecutionFailed(
            UUID scheduleId,
            UUID transferId,
            String error,
            Instant retryAfter,
            Instant updatedAt);

    record ScheduledTransferItem(
            UUID scheduleId,
            String ownerSubject,
            UUID sourceAccountId,
            UUID destinationAccountId,
            UUID processingBranchId,
            BigDecimal amount,
            String currency,
            String frequency,
            LocalDate nextRunDate,
            String note,
            String status,
            Instant lastExecutedAt,
            UUID lastTransferId,
            String lastError,
            int attemptCount,
            Instant createdAt,
            Instant updatedAt) {
    }
}
