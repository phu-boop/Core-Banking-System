package com.banking.platform.account.application;

import com.banking.platform.account.application.port.out.AccountLifecycleRepository;
import com.banking.platform.account.application.port.out.AccountRepository;
import com.banking.platform.account.domain.AccountLifecycleAction;
import com.banking.platform.account.domain.AccountLifecycleListResponse;
import com.banking.platform.account.domain.AccountLifecycleRequestRecord;
import com.banking.platform.account.domain.AccountLifecycleResponse;
import com.banking.platform.account.domain.AccountLifecycleResponse.ActorSummary;
import com.banking.platform.account.domain.AccountLifecycleResponse.DecisionSummary;
import com.banking.platform.account.domain.AccountOpeningDecisionType;
import com.banking.platform.account.domain.AccountOpeningStatus;
import com.banking.platform.account.domain.AccountResponse;
import com.banking.platform.account.integration.BranchReference;
import com.banking.platform.account.integration.BranchReferenceClient;
import com.banking.platform.account.integration.IdentityPrincipal;
import com.banking.platform.account.integration.LedgerBalance;
import com.banking.platform.account.integration.LedgerBalanceClient;
import com.banking.platform.account.web.AccountOpeningDecisionRequest;
import com.banking.platform.account.web.CreateAccountLifecycleRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Maker-checker workflow for account BLOCK / UNBLOCK / CLOSE.
 * All outbound HTTP calls (Identity, Branch) execute strictly outside DB write transactions.
 */
@Service
public class AccountLifecycleService {
    private static final String OP_REQUEST = "ACCOUNT_LIFECYCLE_REQUEST";
    private static final String OP_DECISION = "ACCOUNT_LIFECYCLE_DECISION";

    private final AccountLifecycleRepository lifecycleRepository;
    private final AccountRepository accountRepository;
    private final AccountLifecycleAuthorizationService authorization;
    private final BranchReferenceClient branchReferenceClient;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;
    private final LedgerBalanceClient ledgerBalanceClient;
    private final boolean closeBalanceCheckEnabled;

    public AccountLifecycleService(
            AccountLifecycleRepository lifecycleRepository,
            AccountRepository accountRepository,
            AccountLifecycleAuthorizationService authorization,
            BranchReferenceClient branchReferenceClient,
            TransactionTemplate transactionTemplate,
            ObjectMapper objectMapper,
            LedgerBalanceClient ledgerBalanceClient,
            @Value("${account.lifecycle.close-balance-check-enabled:true}") boolean closeBalanceCheckEnabled) {
        this.lifecycleRepository = lifecycleRepository;
        this.accountRepository = accountRepository;
        this.authorization = authorization;
        this.branchReferenceClient = branchReferenceClient;
        this.transactionTemplate = transactionTemplate;
        this.objectMapper = objectMapper;
        this.ledgerBalanceClient = ledgerBalanceClient;
        this.closeBalanceCheckEnabled = closeBalanceCheckEnabled;
    }

    public AccountLifecycleResponse createRequest(
            CreateAccountLifecycleRequest request,
            Jwt jwt,
            String idempotencyKey,
            String correlationId) {
        CreateAccountLifecycleRequest normalized = validateCreateRequest(request);
        String normalizedKey = normalizeIdempotencyKey(idempotencyKey);
        String corr = normalizeCorrelationId(correlationId);
        String actor = actor(jwt);

        IdentityPrincipal principal = authorization.resolvePrincipal(jwt);
        authorization.requireRequest(principal, normalized.branchId());

        String payloadHash = payloadHash(normalized);
        var existing = lifecycleRepository.findIdempotency(actor, OP_REQUEST, normalizedKey);
        if (existing.isPresent()) {
            return handleExistingIdempotency(existing.get(), payloadHash);
        }

        requireActiveBranch(normalized.branchId(), corr);
        AccountResponse account = accountRepository.findById(normalized.accountId())
                .orElseThrow(() -> new AccountService.AccountNotFoundException(normalized.accountId()));
        if (!normalized.action().allowsTransitionFrom(account.status())) {
            throw new AccountService.InvalidAccountTransitionException(
                    account.status(), normalized.action().targetStatus());
        }

        return transactionTemplate.execute(status -> {
            int inserted = lifecycleRepository.insertIdempotencyReservation(
                    actor, OP_REQUEST, normalizedKey, payloadHash);
            var reservation = lifecycleRepository.findIdempotency(actor, OP_REQUEST, normalizedKey)
                    .orElseThrow(() -> new IllegalStateException("Idempotency reservation missing"));
            if (inserted == 0) {
                return handleExistingIdempotency(reservation, payloadHash);
            }
            if (!reservation.payloadHash().equals(payloadHash)) {
                throw new AccountService.IdempotencyConflictException();
            }

            UUID requestId = UUID.randomUUID();
            AccountLifecycleRequestRecord toInsert = new AccountLifecycleRequestRecord(
                    requestId, account.accountId(), account.partyId(), normalized.branchId(),
                    normalized.action(), account.status(), normalized.action().targetStatus(),
                    AccountOpeningStatus.PENDING_APPROVAL, normalized.reason(),
                    principal.userId(), actor,
                    null, null, null, null, null, corr, null, null);
            AccountLifecycleRequestRecord saved;
            try {
                saved = lifecycleRepository.insertRequest(toInsert);
            } catch (DuplicateKeyException exception) {
                throw new PendingLifecycleRequestExistsException();
            }
            lifecycleRepository.appendAudit(
                    saved.requestId(), saved.accountId(), saved.partyId(), saved.branchId(),
                    actor, principal.userId(), "REQUEST_CREATED", "SUCCESS", corr);
            AccountLifecycleResponse response = toResponse(saved, account.accountNumber());
            lifecycleRepository.completeIdempotency(actor, OP_REQUEST, normalizedKey, writeJson(response));
            return response;
        });
    }

    public AccountLifecycleResponse get(UUID requestId, Jwt jwt) {
        IdentityPrincipal principal = authorization.resolvePrincipal(jwt);
        AccountLifecycleRequestRecord record = lifecycleRepository.findById(requestId)
                .orElseThrow(AccountLifecycleRequestNotFoundException::new);
        if (!authorization.canRead(principal, record.branchId(), record.initiatorUserId())) {
            throw new AccountLifecycleRequestNotFoundException();
        }
        String accountNumber = accountRepository.findById(record.accountId())
                .map(AccountResponse::accountNumber).orElse("");
        return toResponse(record, accountNumber);
    }

    public AccountLifecycleListResponse list(
            UUID branchId, AccountOpeningStatus status, int page, int size, Jwt jwt) {
        if (branchId == null) {
            throw new AccountService.InvalidAccountException("branchId is required");
        }
        if (page < 0 || size < 1 || size > 100) {
            throw new AccountService.InvalidAccountException("page must be >= 0 and size must be 1..100");
        }
        IdentityPrincipal principal = authorization.resolvePrincipal(jwt);
        authorization.requireList(principal, branchId);
        List<AccountLifecycleRequestRecord> records = lifecycleRepository.listByBranch(
                branchId, status, page * size, size);
        long total = lifecycleRepository.countByBranch(branchId, status);
        List<AccountLifecycleResponse> items = records.stream()
                .map(record -> {
                    String accountNumber = accountRepository.findById(record.accountId())
                            .map(AccountResponse::accountNumber).orElse("");
                    return toResponse(record, accountNumber);
                })
                .toList();
        return new AccountLifecycleListResponse(items, page, size, total);
    }

    public AccountLifecycleResponse decide(
            UUID requestId,
            AccountOpeningDecisionRequest request,
            Jwt jwt,
            String idempotencyKey,
            String correlationId) {
        AccountOpeningDecisionRequest normalized = validateDecisionRequest(request);
        String normalizedKey = normalizeIdempotencyKey(idempotencyKey);
        String corr = normalizeCorrelationId(correlationId);
        String actor = actor(jwt);

        IdentityPrincipal principal = authorization.resolvePrincipal(jwt);
        String payloadHash = payloadHash(normalized);
        var existing = lifecycleRepository.findIdempotency(actor, OP_DECISION, normalizedKey);
        if (existing.isPresent()) {
            return handleExistingIdempotency(existing.get(), payloadHash);
        }

        AccountLifecycleRequestRecord snapshot = lifecycleRepository.findById(requestId)
                .orElseThrow(AccountLifecycleRequestNotFoundException::new);
        authorization.requireApprove(principal, snapshot.branchId());
        authorization.assertMakerChecker(
                principal, actor, snapshot.initiatorUserId(), snapshot.initiatorActor());

        return transactionTemplate.execute(status -> {
            int inserted = lifecycleRepository.insertIdempotencyReservation(
                    actor, OP_DECISION, normalizedKey, payloadHash);
            var reservation = lifecycleRepository.findIdempotency(actor, OP_DECISION, normalizedKey)
                    .orElseThrow(() -> new IllegalStateException("Idempotency reservation missing"));
            if (inserted == 0) {
                return handleExistingIdempotency(reservation, payloadHash);
            }
            if (!reservation.payloadHash().equals(payloadHash)) {
                throw new AccountService.IdempotencyConflictException();
            }

            AccountLifecycleRequestRecord locked = lifecycleRepository.lockForDecision(requestId)
                    .orElseThrow(AccountLifecycleRequestNotFoundException::new);
            if (locked.status() != AccountOpeningStatus.PENDING_APPROVAL) {
                throw new InvalidAccountLifecycleStateException();
            }
            authorization.requireApprove(principal, locked.branchId());
            authorization.assertMakerChecker(
                    principal, actor, locked.initiatorUserId(), locked.initiatorActor());

            AccountResponse account = accountRepository.findById(locked.accountId())
                    .orElseThrow(() -> new AccountService.AccountNotFoundException(locked.accountId()));

            AccountLifecycleRequestRecord updated;
            if (normalized.decision() == AccountOpeningDecisionType.REJECT) {
                int rows = lifecycleRepository.markRejected(
                        requestId, principal.userId(), actor, normalized.reason());
                if (rows != 1) {
                    throw new InvalidAccountLifecycleStateException();
                }
                lifecycleRepository.appendAudit(
                        requestId, locked.accountId(), locked.partyId(), locked.branchId(),
                        actor, principal.userId(), "REQUEST_REJECTED", "SUCCESS", corr);
                updated = lifecycleRepository.findById(requestId).orElseThrow();
            } else {
                if (locked.action() == AccountLifecycleAction.CLOSE && closeBalanceCheckEnabled) {
                    LedgerBalance balance = ledgerBalanceClient.getBalance(
                            locked.accountId(), corr);
                    if (balance == null
                            || balance.balance() == null
                            || !locked.accountId().equals(balance.accountId())
                            || balance.balance().compareTo(java.math.BigDecimal.ZERO) != 0) {
                        if (balance == null
                                || !locked.accountId().equals(balance.accountId())
                                || balance.balance() == null) {
                            throw new LedgerBalanceClient.LedgerBalanceUnavailableException(null);
                        }
                        throw new AccountNonZeroBalanceException();
                    }
                }
                boolean transitioned = accountRepository.transition(
                        locked.accountId(), locked.fromStatus(), locked.targetStatus(),
                        locked.reason(), actor, corr);
                if (!transitioned) {
                    throw new AccountService.InvalidAccountTransitionException(
                            locked.fromStatus(), locked.targetStatus());
                }
                int rows = lifecycleRepository.markCompleted(
                        requestId, principal.userId(), actor, normalized.reason());
                if (rows != 1) {
                    throw new InvalidAccountLifecycleStateException();
                }
                lifecycleRepository.appendAudit(
                        requestId, locked.accountId(), locked.partyId(), locked.branchId(),
                        actor, principal.userId(), "REQUEST_APPROVED", "SUCCESS", corr);
                lifecycleRepository.appendAudit(
                        requestId, locked.accountId(), locked.partyId(), locked.branchId(),
                        actor, principal.userId(), "STATUS_TRANSITIONED", "SUCCESS", corr);
                updated = lifecycleRepository.findById(requestId).orElseThrow();
            }

            AccountLifecycleResponse response = toResponse(updated, account.accountNumber());
            lifecycleRepository.completeIdempotency(actor, OP_DECISION, normalizedKey, writeJson(response));
            return response;
        });
    }

    private CreateAccountLifecycleRequest validateCreateRequest(CreateAccountLifecycleRequest request) {
        if (request == null || request.accountId() == null || request.branchId() == null
                || request.action() == null || request.reason() == null) {
            throw new AccountService.InvalidAccountException(
                    "accountId, branchId, action, and reason are required");
        }
        String reason = request.reason().trim();
        if (reason.isEmpty() || reason.length() > 120) {
            throw new AccountService.InvalidAccountException("reason must be 1..120 characters");
        }
        return new CreateAccountLifecycleRequest(
                request.accountId(), request.branchId(), request.action(), reason);
    }

    private AccountOpeningDecisionRequest validateDecisionRequest(AccountOpeningDecisionRequest request) {
        if (request == null || request.decision() == null) {
            throw new AccountService.InvalidAccountException("decision is required");
        }
        String reason = request.reason() == null ? null : request.reason().trim();
        if (request.decision() == AccountOpeningDecisionType.REJECT
                && (reason == null || reason.isEmpty())) {
            throw new AccountService.InvalidAccountException("reason is required when rejecting");
        }
        if (reason != null && reason.length() > 500) {
            throw new AccountService.InvalidAccountException("reason must not exceed 500 characters");
        }
        return new AccountOpeningDecisionRequest(request.decision(), reason);
    }

    private void requireActiveBranch(UUID branchId, String correlationId) {
        BranchReference branch = branchReferenceClient.findById(branchId, correlationId)
                .orElseThrow(AccountOpeningService.BranchNotEligibleException::new);
        if (!branchId.equals(branch.branchId()) || !"ACTIVE".equals(branch.status())) {
            throw new AccountOpeningService.BranchNotEligibleException();
        }
    }

    private AccountLifecycleResponse handleExistingIdempotency(
            AccountLifecycleRepository.IdempotencyRecord record, String payloadHash) {
        if (!record.payloadHash().equals(payloadHash)) {
            throw new AccountService.IdempotencyConflictException();
        }
        if (record.responseBody() == null) {
            throw new AccountService.IdempotencyInProgressException();
        }
        try {
            return objectMapper.readValue(record.responseBody(), AccountLifecycleResponse.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot read lifecycle idempotency response", exception);
        }
    }

    private AccountLifecycleResponse toResponse(
            AccountLifecycleRequestRecord record, String accountNumber) {
        DecisionSummary decision = record.decision() == null
                ? null
                : new DecisionSummary(
                        record.decision(),
                        record.decisionReason(),
                        record.decidedByUserId(),
                        record.decidedAt());
        return new AccountLifecycleResponse(
                record.requestId(),
                record.accountId(),
                maskAccountNumber(accountNumber),
                record.partyId(),
                record.branchId(),
                record.action(),
                record.fromStatus(),
                record.targetStatus(),
                record.status(),
                record.reason(),
                new ActorSummary(record.initiatorUserId()),
                decision,
                record.correlationId(),
                record.createdAt(),
                record.updatedAt());
    }

    private String maskAccountNumber(String accountNumber) {
        if (accountNumber == null || accountNumber.isEmpty()) {
            return "****";
        }
        if (accountNumber.length() <= 4) {
            return "****" + accountNumber;
        }
        return "****" + accountNumber.substring(accountNumber.length() - 4);
    }

    private String normalizeIdempotencyKey(String key) {
        if (key == null) {
            throw new AccountService.InvalidIdempotencyKeyException();
        }
        String trimmed = key.trim();
        if (trimmed.isEmpty() || trimmed.length() > 128) {
            throw new AccountService.InvalidIdempotencyKeyException();
        }
        return trimmed;
    }

    private String normalizeCorrelationId(String corr) {
        if (corr == null || corr.isBlank()) {
            return UUID.randomUUID().toString();
        }
        return corr.trim();
    }

    private String actor(Jwt jwt) {
        return (jwt.getIssuer() == null ? "unknown" : jwt.getIssuer().toString())
                + "/" + jwt.getSubject();
    }

    private String payloadHash(Object payload) {
        try {
            byte[] bytes = objectMapper.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (JsonProcessingException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Cannot hash lifecycle request payload", exception);
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot serialize lifecycle response", exception);
        }
    }

    public static class AccountLifecycleRequestNotFoundException extends RuntimeException {
        public AccountLifecycleRequestNotFoundException() {
            super("Account lifecycle request not found");
        }
    }

    public static class InvalidAccountLifecycleStateException extends RuntimeException {
        public InvalidAccountLifecycleStateException() {
            super("Account lifecycle request is not pending approval");
        }
    }

    public static class PendingLifecycleRequestExistsException extends RuntimeException {
        public PendingLifecycleRequestExistsException() {
            super("A pending lifecycle request already exists for this account");
        }
    }

    public static class AccountNonZeroBalanceException extends RuntimeException {
        public AccountNonZeroBalanceException() {
            super("Account balance must be zero before close");
        }
    }
}
