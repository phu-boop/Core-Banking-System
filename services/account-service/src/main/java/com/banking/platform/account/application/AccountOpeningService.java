package com.banking.platform.account.application;

import com.banking.platform.account.application.port.out.AccountOpeningRepository;
import com.banking.platform.account.application.port.out.AccountRepository;
import com.banking.platform.account.domain.AccountOpeningDecisionType;
import com.banking.platform.account.domain.AccountOpeningListResponse;
import com.banking.platform.account.domain.AccountOpeningRequestRecord;
import com.banking.platform.account.domain.AccountOpeningResponse;
import com.banking.platform.account.domain.AccountOpeningResponse.ActorSummary;
import com.banking.platform.account.domain.AccountOpeningResponse.DecisionSummary;
import com.banking.platform.account.domain.AccountOpeningStatus;
import com.banking.platform.account.domain.AccountOpeningSummaryResponse;
import com.banking.platform.account.domain.AccountResponse;
import com.banking.platform.account.integration.BranchReference;
import com.banking.platform.account.integration.BranchReferenceClient;
import com.banking.platform.account.integration.IdentityPrincipal;
import com.banking.platform.account.integration.PartyReference;
import com.banking.platform.account.integration.PartyReferenceClient;
import com.banking.platform.account.web.AccountOpeningDecisionRequest;
import com.banking.platform.account.web.CreateAccountOpeningRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Teller-assisted account-opening workflow with Maker-Checker (four-eyes) control.
 *
 * <p>All outbound HTTP calls (Identity, Party, Branch) run strictly OUTSIDE database
 * write transactions to avoid holding row locks or DB connections across network I/O (BR-016).
 */
@Service
public class AccountOpeningService {
    private static final String OP_REQUEST = "ACCOUNT_OPENING_REQUEST";
    private static final String OP_DECISION = "ACCOUNT_OPENING_DECISION";
    private static final String OP_CANCEL = "ACCOUNT_OPENING_CANCEL";
    private static final Pattern ACCOUNT_NUMBER_PATTERN = Pattern.compile("[A-Za-z0-9-]{6,34}");

    private final AccountOpeningRepository openingRepository;
    private final AccountRepository accountRepository;
    private final AccountOpeningAuthorizationService authorization;
    private final PartyReferenceClient partyReferenceClient;
    private final BranchReferenceClient branchReferenceClient;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;

    public AccountOpeningService(
            AccountOpeningRepository openingRepository,
            AccountRepository accountRepository,
            AccountOpeningAuthorizationService authorization,
            PartyReferenceClient partyReferenceClient,
            BranchReferenceClient branchReferenceClient,
            TransactionTemplate transactionTemplate,
            ObjectMapper objectMapper) {
        this.openingRepository = openingRepository;
        this.accountRepository = accountRepository;
        this.authorization = authorization;
        this.partyReferenceClient = partyReferenceClient;
        this.branchReferenceClient = branchReferenceClient;
        this.transactionTemplate = transactionTemplate;
        this.objectMapper = objectMapper;
    }

    public AccountOpeningResponse createRequest(
            CreateAccountOpeningRequest request,
            Jwt jwt,
            String idempotencyKey,
            String correlationId) {
        CreateAccountOpeningRequest normalized = validateCreateRequest(request);
        String normalizedKey = normalizeIdempotencyKey(idempotencyKey);
        String corr = normalizeCorrelationId(correlationId);
        String actor = actor(jwt);

        // 1. Resolve principal & enforce BRANCH grant (HTTP outside TX)
        IdentityPrincipal principal = authorization.resolvePrincipal(jwt);
        authorization.requireRequest(principal, normalized.branchId());

        // 2. Fast-path idempotency replay check before external Party/Branch calls
        String payloadHash = payloadHash(normalized);
        var existing = openingRepository.findIdempotency(actor, OP_REQUEST, normalizedKey);
        if (existing.isPresent()) {
            return handleExistingIdempotency(existing.get(), payloadHash);
        }

        // 3. Validate Party & Branch outside write TX (BR-016)
        requireActiveIndividualParty(normalized.partyId(), corr);
        requireActiveBranch(normalized.branchId(), corr);

        // 4. Short write TX: reserve idempotency + insert request + append-only audit + complete
        return transactionTemplate.execute(status -> {
            int inserted = openingRepository.insertIdempotencyReservation(
                    actor, OP_REQUEST, normalizedKey, payloadHash);
            var reservation = openingRepository.findIdempotency(actor, OP_REQUEST, normalizedKey)
                    .orElseThrow(() -> new IllegalStateException("Idempotency reservation missing"));
            if (inserted == 0) {
                return handleExistingIdempotency(reservation, payloadHash);
            }
            if (!reservation.payloadHash().equals(payloadHash)) {
                throw new AccountService.IdempotencyConflictException();
            }

            UUID requestId = UUID.randomUUID();
            AccountOpeningRequestRecord toInsert = new AccountOpeningRequestRecord(
                    requestId, normalized.partyId(), normalized.branchId(),
                    normalized.accountNumber(), "PAYMENT", "VND",
                    AccountOpeningStatus.PENDING_APPROVAL,
                    normalized.kycReference(), normalized.customerRequestReference(),
                    normalized.note(),
                    principal.userId(), actor,
                    null, null, null, null, null, null, corr, null, null);
            AccountOpeningRequestRecord saved;
            try {
                saved = openingRepository.insertRequest(toInsert);
            } catch (DuplicateKeyException ex) {
                throw new PendingAccountNumberExistsException();
            }
            openingRepository.recordAudit(
                    saved.requestId(), saved.partyId(), saved.branchId(),
                    actor, principal.userId(), "REQUEST_CREATED", "SUCCESS", corr);
            AccountOpeningResponse response = toResponse(saved);
            openingRepository.completeIdempotency(actor, OP_REQUEST, normalizedKey, writeResponse(response));
            return response;
        });
    }

    public AccountOpeningResponse get(UUID requestId, Jwt jwt) {
        IdentityPrincipal principal = authorization.resolvePrincipal(jwt);
        AccountOpeningRequestRecord record = openingRepository.findById(requestId)
                .orElseThrow(() -> new AccountOpeningRequestNotFoundException(requestId));
        if (!authorization.canRead(principal, record.branchId(), record.initiatorUserId())) {
            // Return 404 to avoid disclosing requests outside the caller's branch scope.
            throw new AccountOpeningRequestNotFoundException(requestId);
        }
        return toResponse(record);
    }

    public AccountOpeningListResponse list(
            UUID branchId, AccountOpeningStatus status, int page, int size, Jwt jwt) {
        if (branchId == null) {
            throw new AccountService.InvalidAccountException("branchId query parameter is required");
        }
        if (page < 0 || size < 1 || size > 100) {
            throw new AccountService.InvalidAccountException(
                    "page must be >= 0 and size must be between 1 and 100");
        }
        IdentityPrincipal principal = authorization.resolvePrincipal(jwt);
        authorization.requireList(principal, branchId);

        int offset = Math.multiplyExact(page, size);
        List<AccountOpeningSummaryResponse> items = openingRepository
                .listByBranch(branchId, status, offset, size)
                .stream()
                .map(this::toSummary)
                .toList();
        long total = openingRepository.countByBranch(branchId, status);
        return new AccountOpeningListResponse(items, page, size, total);
    }

    public AccountOpeningResponse decide(
            UUID requestId,
            AccountOpeningDecisionRequest request,
            Jwt jwt,
            String idempotencyKey,
            String correlationId) {
        AccountOpeningDecisionRequest normalized = validateDecisionRequest(request);
        String normalizedKey = normalizeIdempotencyKey(idempotencyKey);
        String corr = normalizeCorrelationId(correlationId);
        String actor = actor(jwt);

        // 1. Resolve principal (HTTP outside TX)
        IdentityPrincipal principal = authorization.resolvePrincipal(jwt);

        // 2. Fast-path idempotency replay check
        String payloadHash = payloadHash(new DecisionIdempotencyPayload(
                requestId, normalized.decision(), normalized.reason()));
        var existing = openingRepository.findIdempotency(actor, OP_DECISION, normalizedKey);
        if (existing.isPresent()) {
            return handleExistingIdempotency(existing.get(), payloadHash);
        }

        // 3. Pre-TX load, authorization, maker-checker, and Party revalidation
        AccountOpeningRequestRecord snapshot = openingRepository.findById(requestId)
                .orElseThrow(() -> new AccountOpeningRequestNotFoundException(requestId));
        authorization.requireApprove(principal, snapshot.branchId());
        authorization.assertMakerChecker(
                principal, actor, snapshot.initiatorUserId(), snapshot.initiatorActor());

        if (snapshot.status() != AccountOpeningStatus.PENDING_APPROVAL) {
            throw new InvalidAccountOpeningStateException(snapshot.status());
        }
        if (normalized.decision() == AccountOpeningDecisionType.APPROVE) {
            requireActiveIndividualParty(snapshot.partyId(), corr);
        }

        // 4. Short write TX: lock FOR UPDATE, enforce invariants, create account atomically on APPROVE
        return transactionTemplate.execute(txStatus -> {
            int inserted = openingRepository.insertIdempotencyReservation(
                    actor, OP_DECISION, normalizedKey, payloadHash);
            var reservation = openingRepository.findIdempotency(actor, OP_DECISION, normalizedKey)
                    .orElseThrow(() -> new IllegalStateException("Idempotency reservation missing"));
            if (inserted == 0) {
                return handleExistingIdempotency(reservation, payloadHash);
            }
            if (!reservation.payloadHash().equals(payloadHash)) {
                throw new AccountService.IdempotencyConflictException();
            }

            AccountOpeningRequestRecord locked = openingRepository.lockForDecision(requestId)
                    .orElseThrow(() -> new AccountOpeningRequestNotFoundException(requestId));
            authorization.requireApprove(principal, locked.branchId());
            authorization.assertMakerChecker(
                    principal, actor, locked.initiatorUserId(), locked.initiatorActor());
            if (locked.status() != AccountOpeningStatus.PENDING_APPROVAL) {
                throw new InvalidAccountOpeningStateException(locked.status());
            }

            if (normalized.decision() == AccountOpeningDecisionType.REJECT) {
                openingRepository.markRejected(
                        requestId, principal.userId(), actor, normalized.reason());
                openingRepository.recordAudit(
                        requestId, locked.partyId(), locked.branchId(),
                        actor, principal.userId(), "REQUEST_REJECTED", "SUCCESS", corr);
            } else {
                AccountResponse account;
                try {
                    account = accountRepository.create(
                            UUID.randomUUID(), locked.accountNumber(), locked.partyId());
                } catch (DuplicateKeyException ex) {
                    throw new AccountService.DuplicateAccountException();
                }
                accountRepository.recordCreated(
                        account.accountId(), account.partyId(), actor, corr);
                openingRepository.markCompleted(
                        requestId, principal.userId(), actor, normalized.reason(), account.accountId());
                openingRepository.recordAudit(
                        requestId, locked.partyId(), locked.branchId(),
                        actor, principal.userId(), "REQUEST_APPROVED", "SUCCESS", corr);
                openingRepository.recordAudit(
                        requestId, locked.partyId(), locked.branchId(),
                        actor, principal.userId(), "ACCOUNT_CREATED", "SUCCESS", corr);
            }

            AccountOpeningRequestRecord updated = openingRepository.findById(requestId).orElseThrow();
            AccountOpeningResponse response = toResponse(updated);
            openingRepository.completeIdempotency(actor, OP_DECISION, normalizedKey, writeResponse(response));
            return response;
        });
    }

    public AccountOpeningResponse cancel(
            UUID requestId,
            Jwt jwt,
            String idempotencyKey,
            String correlationId) {
        String normalizedKey = normalizeIdempotencyKey(idempotencyKey);
        String corr = normalizeCorrelationId(correlationId);
        String actor = actor(jwt);
        String payloadHash = payloadHash(new CancelIdempotencyPayload(requestId));

        IdentityPrincipal principal = authorization.resolvePrincipal(jwt);
        var existing = openingRepository.findIdempotency(actor, OP_CANCEL, normalizedKey);
        if (existing.isPresent()) {
            return handleExistingIdempotency(existing.get(), payloadHash);
        }

        AccountOpeningRequestRecord snapshot = openingRepository.findById(requestId)
                .orElseThrow(() -> new AccountOpeningRequestNotFoundException(requestId));
        authorization.requireRequest(principal, snapshot.branchId());
        if (!principal.userId().equals(snapshot.initiatorUserId())
                || (snapshot.initiatorActor() != null && !snapshot.initiatorActor().equals(actor))) {
            throw new RequestNotMakerException();
        }
        if (snapshot.status() != AccountOpeningStatus.PENDING_APPROVAL) {
            throw new InvalidAccountOpeningStateException(snapshot.status());
        }

        return transactionTemplate.execute(txStatus -> {
            int inserted = openingRepository.insertIdempotencyReservation(
                    actor, OP_CANCEL, normalizedKey, payloadHash);
            var reservation = openingRepository.findIdempotency(actor, OP_CANCEL, normalizedKey)
                    .orElseThrow(() -> new IllegalStateException("Idempotency reservation missing"));
            if (inserted == 0) {
                return handleExistingIdempotency(reservation, payloadHash);
            }
            if (!reservation.payloadHash().equals(payloadHash)) {
                throw new AccountService.IdempotencyConflictException();
            }

            AccountOpeningRequestRecord locked = openingRepository.lockForDecision(requestId)
                    .orElseThrow(() -> new AccountOpeningRequestNotFoundException(requestId));
            authorization.requireRequest(principal, locked.branchId());
            if (!principal.userId().equals(locked.initiatorUserId())
                    || (locked.initiatorActor() != null && !locked.initiatorActor().equals(actor))) {
                throw new RequestNotMakerException();
            }
            if (locked.status() != AccountOpeningStatus.PENDING_APPROVAL) {
                throw new InvalidAccountOpeningStateException(locked.status());
            }

            openingRepository.markCancelled(requestId);
            openingRepository.recordAudit(
                    requestId, locked.partyId(), locked.branchId(),
                    actor, principal.userId(), "REQUEST_CANCELLED", "SUCCESS", corr);

            AccountOpeningRequestRecord updated = openingRepository.findById(requestId).orElseThrow();
            AccountOpeningResponse response = toResponse(updated);
            openingRepository.completeIdempotency(actor, OP_CANCEL, normalizedKey, writeResponse(response));
            return response;
        });
    }

    private CreateAccountOpeningRequest validateCreateRequest(CreateAccountOpeningRequest request) {
        if (request == null || request.partyId() == null || request.branchId() == null) {
            throw new AccountService.InvalidAccountException("partyId and branchId are required");
        }
        String accountNumber = request.accountNumber() == null ? "" : request.accountNumber().trim();
        if (!ACCOUNT_NUMBER_PATTERN.matcher(accountNumber).matches()) {
            throw new AccountService.InvalidAccountException(
                    "accountNumber must be 6-34 alphanumeric or hyphen characters");
        }
        String kycRef = trimRequired(request.kycReference(), 128, "kycReference");
        String customerRef = trimRequired(request.customerRequestReference(), 128, "customerRequestReference");
        String note = request.note() == null ? null : request.note().trim();
        if (note != null && note.isEmpty()) {
            note = null;
        }
        if (note != null && note.length() > 500) {
            throw new AccountService.InvalidAccountException("note must be at most 500 characters");
        }
        return new CreateAccountOpeningRequest(
                request.partyId(), request.branchId(), accountNumber, kycRef, customerRef, note);
    }

    private AccountOpeningDecisionRequest validateDecisionRequest(AccountOpeningDecisionRequest request) {
        if (request == null || request.decision() == null) {
            throw new AccountService.InvalidAccountException("decision (APPROVE or REJECT) is required");
        }
        String reason = request.reason() == null ? null : request.reason().trim();
        if (reason != null && reason.isEmpty()) {
            reason = null;
        }
        if (request.decision() == AccountOpeningDecisionType.REJECT && reason == null) {
            throw new AccountService.InvalidAccountException("reason is required when rejecting a request");
        }
        if (reason != null && reason.length() > 500) {
            throw new AccountService.InvalidAccountException("reason must be at most 500 characters");
        }
        return new AccountOpeningDecisionRequest(request.decision(), reason);
    }

    private String trimRequired(String value, int maxLength, String fieldName) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty() || trimmed.length() > maxLength) {
            throw new AccountService.InvalidAccountException(
                    fieldName + " is required and must be at most " + maxLength + " characters");
        }
        return trimmed;
    }

    private void requireActiveIndividualParty(UUID partyId, String correlationId) {
        PartyReference party = partyReferenceClient.findById(partyId, correlationId)
                .orElseThrow(AccountService.AccountOwnerNotEligibleException::new);
        if (!partyId.equals(party.partyId())
                || !"INDIVIDUAL".equals(party.partyType())
                || !"ACTIVE".equals(party.status())) {
            throw new AccountService.AccountOwnerNotEligibleException();
        }
    }

    private void requireActiveBranch(UUID branchId, String correlationId) {
        BranchReference branch = branchReferenceClient.findById(branchId, correlationId)
                .orElseThrow(BranchNotEligibleException::new);
        if (!branchId.equals(branch.branchId()) || !"ACTIVE".equals(branch.status())) {
            throw new BranchNotEligibleException();
        }
    }

    private AccountOpeningResponse handleExistingIdempotency(
            AccountOpeningRepository.IdempotencyRecord record, String payloadHash) {
        if (!record.payloadHash().equals(payloadHash)) {
            throw new AccountService.IdempotencyConflictException();
        }
        if (record.responseBody() == null) {
            throw new AccountService.IdempotencyInProgressException();
        }
        return readResponse(record.responseBody());
    }

    private String normalizeIdempotencyKey(String key) {
        if (key == null || key.isBlank() || key.trim().length() > 128) {
            throw new AccountService.InvalidIdempotencyKeyException();
        }
        return key.trim();
    }

    private String normalizeCorrelationId(String correlationId) {
        return (correlationId == null || correlationId.isBlank()) ? "none" : correlationId.trim();
    }

    private String actor(Jwt jwt) {
        return jwt.getIssuer() + "/" + jwt.getSubject();
    }

    private String maskAccountNumber(String accountNumber) {
        if (accountNumber == null || accountNumber.length() <= 4) {
            return "****";
        }
        return "****" + accountNumber.substring(accountNumber.length() - 4);
    }

    private AccountOpeningResponse toResponse(AccountOpeningRequestRecord r) {
        DecisionSummary decision = r.decision() == null ? null : new DecisionSummary(
                r.decision(),
                new ActorSummary(r.decidedByUserId(), r.decidedByActor()),
                r.decisionReason(),
                r.decidedAt());
        return new AccountOpeningResponse(
                r.requestId(), r.status(), r.partyId(), r.branchId(),
                maskAccountNumber(r.accountNumber()), r.accountType(), r.currency(),
                r.kycReference(), r.customerRequestReference(), r.note(), r.accountId(),
                new ActorSummary(r.initiatorUserId(), r.initiatorActor()),
                decision, r.createdAt(), r.updatedAt());
    }

    private AccountOpeningSummaryResponse toSummary(AccountOpeningRequestRecord r) {
        return new AccountOpeningSummaryResponse(
                r.requestId(), r.status(), r.partyId(), r.branchId(),
                maskAccountNumber(r.accountNumber()), r.accountType(), r.currency(),
                r.kycReference(), r.customerRequestReference(), r.accountId(),
                r.createdAt(), r.updatedAt());
    }

    private String payloadHash(Object payload) {
        try {
            byte[] bytes = objectMapper.writeValueAsBytes(payload);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (JsonProcessingException | NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Cannot canonicalize account opening payload", ex);
        }
    }

    private String writeResponse(AccountOpeningResponse response) {
        try {
            return objectMapper.writeValueAsString(response);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot serialize account opening response", ex);
        }
    }

    private AccountOpeningResponse readResponse(String json) {
        try {
            return objectMapper.readValue(json, AccountOpeningResponse.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Stored account opening idempotency response is invalid", ex);
        }
    }

    private record DecisionIdempotencyPayload(
            UUID requestId, AccountOpeningDecisionType decision, String reason) {}

    private record CancelIdempotencyPayload(UUID requestId) {}

    public static class AccountOpeningRequestNotFoundException extends RuntimeException {
        public AccountOpeningRequestNotFoundException(UUID requestId) {
            super("Account opening request not found: " + requestId);
        }
    }

    public static class InvalidAccountOpeningStateException extends RuntimeException {
        public InvalidAccountOpeningStateException(AccountOpeningStatus status) {
            super("Account opening request is not pending approval: " + status);
        }
    }

    public static class PendingAccountNumberExistsException extends RuntimeException {
        public PendingAccountNumberExistsException() {
            super("A pending account opening request already exists for this account number");
        }
    }

    public static class RequestNotMakerException extends RuntimeException {
        public RequestNotMakerException() {
            super("Only the original maker can cancel a pending account opening request");
        }
    }

    public static class BranchNotEligibleException extends RuntimeException {
        public BranchNotEligibleException() {
            super("Branch must exist and be ACTIVE");
        }
    }
}
