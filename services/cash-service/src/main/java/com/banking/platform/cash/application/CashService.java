package com.banking.platform.cash.application;

import com.banking.platform.cash.application.CashExceptions.CashConflictException;
import com.banking.platform.cash.application.CashExceptions.CashNotFoundException;
import com.banking.platform.cash.application.CashExceptions.InvalidCashException;
import com.banking.platform.cash.application.port.out.CashRepository;
import com.banking.platform.cash.application.port.out.CashRepository.IdempotencyRecord;
import com.banking.platform.cash.domain.CashModels.CashDecisionRequest;
import com.banking.platform.cash.domain.CashModels.CashDrawer;
import com.banking.platform.cash.domain.CashModels.CashPageResponse;
import com.banking.platform.cash.domain.CashModels.CashReceiptRecord;
import com.banking.platform.cash.domain.CashModels.CashTransactionRecord;
import com.banking.platform.cash.domain.CashModels.CreateCashRequest;
import com.banking.platform.cash.domain.CashTransactionStatus;
import com.banking.platform.cash.domain.CashTransactionType;
import com.banking.platform.cash.integration.AccountEligibilityClient;
import com.banking.platform.cash.integration.AccountEligibilityClient.StaffAccountEligibility;
import com.banking.platform.cash.integration.IdentityPrincipalClient.IdentityPrincipal;
import com.banking.platform.cash.integration.LedgerPostingClient;
import com.banking.platform.cash.integration.LedgerPostingClient.JournalCommand;
import com.banking.platform.cash.integration.LedgerPostingClient.JournalLine;
import com.banking.platform.cash.integration.LedgerPostingClient.LedgerOutcomeUnknownException;
import com.banking.platform.cash.integration.LedgerPostingClient.LedgerRejectedException;
import com.banking.platform.cash.integration.LedgerPostingClient.PostedJournal;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CashService {
    private static final String VND = "VND";
    private final CashRepository repository;
    private final AccountEligibilityClient accountClient;
    private final LedgerPostingClient ledgerClient;
    private final CashAuthorizationService authorization;
    private final ObjectMapper objectMapper;
    private final BigDecimal withdrawalApprovalThreshold;

    public CashService(
            CashRepository repository,
            AccountEligibilityClient accountClient,
            LedgerPostingClient ledgerClient,
            CashAuthorizationService authorization,
            ObjectMapper objectMapper,
            @Value("${cash.approval.withdrawal-threshold-vnd:50000000}") BigDecimal withdrawalApprovalThreshold) {
        this.repository = repository;
        this.accountClient = accountClient;
        this.ledgerClient = ledgerClient;
        this.authorization = authorization;
        this.objectMapper = objectMapper;
        this.withdrawalApprovalThreshold = withdrawalApprovalThreshold;
    }

    @Transactional
    public CashTransactionRecord submit(
            CashTransactionType type,
            CreateCashRequest request,
            String idempotencyKey,
            IdentityPrincipal principal,
            String actorSubject,
            String correlationId) {
        validateRequest(request, idempotencyKey);
        String operation = type.name();
        String payloadHash = hashPayload(type, request);
        Optional<IdempotencyRecord> existing = repository.findIdempotency(
                idempotencyKey, actorSubject, request.branchId(), operation);
        if (existing.isPresent()) {
            if (!existing.get().payloadHash().equals(payloadHash)) {
                throw new CashConflictException(
                        "CASH.IDEMPOTENCY_CONFLICT",
                        "Idempotency-Key conflicts with a different payload.");
            }
            return repository.findTransaction(existing.get().transactionId())
                    .orElseThrow(() -> new CashNotFoundException("Cash transaction not found"));
        }

        CashDrawer drawer = repository.findOpenDrawerByBranch(request.branchId())
                .orElseThrow(() -> new InvalidCashException(
                        "CASH.DRAWER_CLOSED",
                        "No OPEN cash drawer is configured for this branch."));

        StaffAccountEligibility account = accountClient.getEligibility(request.accountId(), correlationId);
        if (account == null || !account.eligible() || !VND.equalsIgnoreCase(account.currency())) {
            throw new InvalidCashException(
                    "CASH.ACCOUNT_INELIGIBLE",
                    "Account is ineligible for VND cash operations.");
        }

        UUID txId = UUID.randomUUID();
        String operationKey = "cash:" + txId;
        Instant now = Instant.now();
        boolean requiresApproval = type == CashTransactionType.WITHDRAWAL
                && request.amount().compareTo(withdrawalApprovalThreshold) >= 0;
        CashTransactionStatus initialStatus = requiresApproval
                ? CashTransactionStatus.PENDING_APPROVAL
                : CashTransactionStatus.PROCESSING;

        CashTransactionRecord record = new CashTransactionRecord(
                txId, operationKey, request.branchId(), drawer.drawerId(),
                account.accountId(), account.maskedAccountNumber(), type,
                request.amount(), VND, initialStatus, principal.userId(),
                null, null, trimOptional(request.referenceNote()), null,
                correlationId, now, now, null, null);
        repository.insertTransaction(record);
        repository.saveIdempotency(idempotencyKey, actorSubject, request.branchId(),
                operation, payloadHash, txId);
        repository.audit(txId, request.branchId(), principal.userId(), "CREATE",
                initialStatus.name(), null, correlationId);

        if (requiresApproval) {
            return record;
        }
        return postToLedger(record, drawer, principal.userId(), actorSubject, correlationId);
    }

    @Transactional
    public CashTransactionRecord decide(
            UUID transactionId,
            CashDecisionRequest decisionRequest,
            IdentityPrincipal checker,
            String actorSubject,
            String correlationId) {
        CashTransactionRecord current = repository.findTransactionForUpdate(transactionId)
                .orElseThrow(() -> new CashNotFoundException("Cash transaction not found"));
        if (current.status() != CashTransactionStatus.PENDING_APPROVAL) {
            throw new CashConflictException(
                    "CASH.INVALID_STATE",
                    "Only PENDING_APPROVAL transactions can be decided.");
        }
        authorization.assertMakerChecker(current.makerUserId(), checker.userId());
        String decision = decisionRequest != null && decisionRequest.decision() != null
                ? decisionRequest.decision().trim().toUpperCase()
                : "";
        if ("REJECT".equals(decision)) {
            String reason = trimOptional(decisionRequest.reason());
            if (reason == null) {
                throw new InvalidCashException("CASH.INVALID_REQUEST", "Rejection reason is required.");
            }
            repository.updateStatus(transactionId, CashTransactionStatus.REJECTED,
                    checker.userId(), null, reason, null);
            repository.audit(transactionId, current.branchId(), checker.userId(),
                    "REJECT", "REJECTED", reason, correlationId);
            return repository.findTransaction(transactionId).orElseThrow();
        }
        if (!"APPROVE".equals(decision)) {
            throw new InvalidCashException("CASH.INVALID_REQUEST", "Decision must be APPROVE or REJECT.");
        }
        CashDrawer drawer = repository.findOpenDrawerByBranch(current.branchId())
                .orElseThrow(() -> new InvalidCashException(
                        "CASH.DRAWER_CLOSED",
                        "No OPEN cash drawer is configured for this branch."));
        repository.updateStatus(transactionId, CashTransactionStatus.PROCESSING,
                checker.userId(), null, null, null);
        repository.audit(transactionId, current.branchId(), checker.userId(),
                "APPROVE", "PROCESSING", null, correlationId);
        return postToLedger(current, drawer, checker.userId(), actorSubject, correlationId);
    }

    @Transactional
    public CashTransactionRecord reconcile(
            UUID transactionId,
            IdentityPrincipal actor,
            String correlationId) {
        CashTransactionRecord current = repository.findTransactionForUpdate(transactionId)
                .orElseThrow(() -> new CashNotFoundException("Cash transaction not found"));
        if (current.status() != CashTransactionStatus.UNKNOWN
                && current.status() != CashTransactionStatus.PROCESSING) {
            return current;
        }
        try {
            PostedJournal journal = ledgerClient.findByOperationKey(current.operationKey(), correlationId);
            if (journal == null || journal.journalId() == null) {
                repository.updateStatus(transactionId, CashTransactionStatus.UNKNOWN,
                        current.checkerUserId(), null, null, null);
                repository.audit(transactionId, current.branchId(), actor.userId(),
                        "RECONCILE", "UNKNOWN", "Journal not yet visible in ledger", correlationId);
                return repository.findTransaction(transactionId).orElseThrow();
            }
            return finalizePosted(current, journal, actor.userId(), correlationId);
        } catch (LedgerOutcomeUnknownException ex) {
            repository.updateStatus(transactionId, CashTransactionStatus.UNKNOWN,
                    current.checkerUserId(), null, null, null);
            repository.audit(transactionId, current.branchId(), actor.userId(),
                    "RECONCILE", "UNKNOWN", "Ledger unavailable during reconciliation", correlationId);
            return repository.findTransaction(transactionId).orElseThrow();
        }
    }

    @Transactional(readOnly = true)
    public CashTransactionRecord get(UUID transactionId, UUID branchId) {
        CashTransactionRecord record = repository.findTransaction(transactionId)
                .orElseThrow(() -> new CashNotFoundException("Cash transaction not found"));
        if (!record.branchId().equals(branchId)) {
            throw new CashNotFoundException("Cash transaction not found");
        }
        return record;
    }

    @Transactional(readOnly = true)
    public CashPageResponse list(
            UUID branchId, CashTransactionType type, CashTransactionStatus status, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new InvalidCashException("CASH.INVALID_PAGE", "page must be >= 0 and size between 1 and 100.");
        }
        return repository.findTransactions(branchId, type, status, page, size);
    }

    @Transactional(readOnly = true)
    public CashReceiptRecord getReceipt(UUID receiptId, UUID branchId) {
        CashReceiptRecord receipt = repository.findReceipt(receiptId)
                .orElseThrow(() -> new CashNotFoundException("Cash receipt not found"));
        if (!receipt.branchId().equals(branchId)) {
            throw new CashNotFoundException("Cash receipt not found");
        }
        return receipt;
    }

    @Transactional
    public CashReceiptRecord reprintReceipt(
            UUID receiptId, UUID branchId, IdentityPrincipal actor, String reason, String correlationId) {
        getReceipt(receiptId, branchId);
        CashReceiptRecord updated = repository.incrementReprintAndReturn(receiptId)
                .orElseThrow(() -> new CashNotFoundException("Cash receipt not found"));
        repository.audit(updated.transactionId(), branchId, actor.userId(),
                "RECEIPT_REPRINT", "COPIED", trimOptional(reason), correlationId);
        return new CashReceiptRecord(
                updated.receiptId(), updated.receiptNumber(), updated.transactionId(),
                updated.branchId(), updated.reprintCount(), updated.snapshotJson(),
                updated.issuedAt(), true);
    }

    private CashTransactionRecord postToLedger(
            CashTransactionRecord record,
            CashDrawer drawer,
            UUID actorUserId,
            String actorSubject,
            String correlationId) {
        List<JournalLine> entries = record.type() == CashTransactionType.DEPOSIT
                ? List.of(
                        new JournalLine(drawer.glAccountId(), "DEBIT", record.amount()),
                        new JournalLine(record.accountId(), "CREDIT", record.amount()))
                : List.of(
                        new JournalLine(record.accountId(), "DEBIT", record.amount()),
                        new JournalLine(drawer.glAccountId(), "CREDIT", record.amount()));
        JournalCommand command = new JournalCommand(
                record.transactionId(), record.operationKey(), VND, entries,
                record.type() == CashTransactionType.WITHDRAWAL);
        try {
            PostedJournal posted = ledgerClient.postJournal(command, actorSubject, correlationId);
            return finalizePosted(record, posted, actorUserId, correlationId);
        } catch (LedgerRejectedException ex) {
            repository.updateStatus(record.transactionId(), CashTransactionStatus.FAILED,
                    record.checkerUserId(), null, ex.detail(), null);
            repository.audit(record.transactionId(), record.branchId(), actorUserId,
                    "POST", "FAILED", ex.detail(), correlationId);
            return repository.findTransaction(record.transactionId()).orElseThrow();
        } catch (LedgerOutcomeUnknownException ex) {
            repository.updateStatus(record.transactionId(), CashTransactionStatus.UNKNOWN,
                    record.checkerUserId(), null, null, null);
            repository.audit(record.transactionId(), record.branchId(), actorUserId,
                    "POST", "UNKNOWN", "Ledger outcome unknown", correlationId);
            return repository.findTransaction(record.transactionId()).orElseThrow();
        }
    }

    private CashTransactionRecord finalizePosted(
            CashTransactionRecord record,
            PostedJournal journal,
            UUID actorUserId,
            String correlationId) {
        Instant postedAt = journal.postedAt() != null ? journal.postedAt().toInstant() : Instant.now();
        repository.updateStatus(record.transactionId(), CashTransactionStatus.POSTED,
                record.checkerUserId(), journal.journalId(), null, postedAt);
        UUID receiptId = UUID.randomUUID();
        String receiptNumber = "RCP-" + postedAt.toEpochMilli() + "-" + record.transactionId().toString().substring(0, 8).toUpperCase();
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("receiptNumber", receiptNumber);
        snapshot.put("transactionId", record.transactionId());
        snapshot.put("type", record.type().name());
        snapshot.put("amount", record.amount().toPlainString());
        snapshot.put("currency", record.currency());
        snapshot.put("maskedAccountNumber", record.maskedAccountNumber());
        snapshot.put("branchId", record.branchId());
        snapshot.put("ledgerJournalId", journal.journalId());
        snapshot.put("postedAt", postedAt.toString());
        if (record.referenceNote() != null) snapshot.put("referenceNote", record.referenceNote());
        String snapshotJson;
        try {
            snapshotJson = objectMapper.writeValueAsString(snapshot);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Unable to serialize cash receipt snapshot", ex);
        }
        repository.insertReceipt(new CashReceiptRecord(
                receiptId, receiptNumber, record.transactionId(), record.branchId(),
                0, snapshotJson, postedAt, false));
        repository.audit(record.transactionId(), record.branchId(), actorUserId,
                "POST", "POSTED", journal.journalId().toString(), correlationId);
        return repository.findTransaction(record.transactionId()).orElseThrow();
    }

    private void validateRequest(CreateCashRequest request, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 128) {
            throw new InvalidCashException("CASH.INVALID_REQUEST", "Idempotency-Key header is required.");
        }
        if (request == null || request.branchId() == null || request.accountId() == null) {
            throw new InvalidCashException("CASH.INVALID_REQUEST", "branchId and accountId are required.");
        }
        if (request.amount() == null || request.amount().signum() <= 0 || request.amount().scale() > 4) {
            throw new InvalidCashException("CASH.INVALID_REQUEST", "amount must be positive with scale <= 4.");
        }
        if (!VND.equalsIgnoreCase(request.currency())) {
            throw new InvalidCashException("CASH.INVALID_REQUEST", "Only VND cash operations are supported.");
        }
    }

    private static String trimOptional(String value) {
        if (value == null || value.isBlank()) return null;
        return value.trim();
    }

    private static String hashPayload(CashTransactionType type, CreateCashRequest request) {
        try {
            String raw = type.name() + "|" + request.branchId() + "|" + request.accountId()
                    + "|" + request.amount().stripTrailingZeros().toPlainString()
                    + "|" + request.currency().toUpperCase()
                    + "|" + (request.referenceNote() == null ? "" : request.referenceNote().trim());
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to hash cash payload", ex);
        }
    }
}
