package com.banking.platform.cash.application.port.out;

import com.banking.platform.cash.domain.CashModels.CashDrawer;
import com.banking.platform.cash.domain.CashModels.CashPageResponse;
import com.banking.platform.cash.domain.CashModels.CashReceiptRecord;
import com.banking.platform.cash.domain.CashModels.CashTransactionRecord;
import com.banking.platform.cash.domain.CashTransactionStatus;
import com.banking.platform.cash.domain.CashTransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CashRepository {
    Optional<CashDrawer> findOpenDrawerByBranch(UUID branchId);

    Optional<CashDrawer> findDrawerByBranch(UUID branchId);

    CashDrawer upsertDrawerOpen(UUID drawerId, UUID branchId, UUID glAccountId, String currency);

    Optional<CashDrawer> updateDrawerStatus(UUID branchId, String status);

    DrawerDailySummary summarizeBranchToday(UUID branchId);

    Optional<IdempotencyRecord> findIdempotency(
            String key, String actorSubject, UUID branchId, String operation);

    void saveIdempotency(
            String key, String actorSubject, UUID branchId, String operation,
            String payloadHash, UUID transactionId);

    void insertTransaction(CashTransactionRecord record);

    Optional<CashTransactionRecord> findTransaction(UUID transactionId);

    Optional<CashTransactionRecord> findTransactionForUpdate(UUID transactionId);

    CashPageResponse findTransactions(
            UUID branchId, CashTransactionType type, CashTransactionStatus status, int page, int size);

    void updateStatus(
            UUID transactionId, CashTransactionStatus status, UUID checkerUserId,
            UUID ledgerJournalId, String rejectionReason, Instant postedAt);

    void insertReceipt(CashReceiptRecord receipt);

    Optional<CashReceiptRecord> findReceipt(UUID receiptId);

    Optional<CashReceiptRecord> incrementReprintAndReturn(UUID receiptId);

    void audit(UUID transactionId, UUID branchId, UUID actorUserId, String action,
               String result, String detail, String correlationId);

    List<CashAuditEntry> findAuditByTransaction(UUID transactionId, UUID branchId);

    record IdempotencyRecord(UUID transactionId, String payloadHash) {}

    record CashAuditEntry(
            UUID auditId,
            UUID transactionId,
            UUID branchId,
            UUID actorUserId,
            String action,
            String result,
            String detail,
            String correlationId,
            Instant createdAt) {}

    record DrawerDailySummary(
            BigDecimal depositTotal,
            BigDecimal withdrawalTotal,
            long postedCount,
            long pendingApprovalCount,
            long unknownCount) {}
}
