package com.banking.platform.transfer.application;

import com.banking.platform.transfer.domain.RetailTransferPageResponse;
import com.banking.platform.transfer.domain.RetailTransferRecord;
import com.banking.platform.transfer.domain.RetailTransferRequest;
import com.banking.platform.transfer.domain.TransferStatus;
import com.banking.platform.transfer.integration.LedgerExecutionClient;
import com.banking.platform.transfer.integration.ServiceIdentityRejectedException;
import com.banking.platform.transfer.integration.AccountEligibilityClient;
import com.banking.platform.transfer.integration.IdentityPrincipalClient;
import com.banking.platform.transfer.application.port.out.RetailTransferRepository;
import com.banking.platform.transfer.application.port.out.RetailTransferRepository.RetailIdempotencyRecord;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.beans.factory.annotation.Autowired;

@Service
public class RetailTransferService {
    private static final String OPERATION = "retail-internal-transfer";
    private static final Set<TransferStatus> RETAIL_HISTORY_STATUSES = Set.of(
            TransferStatus.ACCEPTED,
            TransferStatus.PROCESSING,
            TransferStatus.UNKNOWN,
            TransferStatus.SETTLED,
            TransferStatus.FAILED);
    private static final Logger LOGGER = LoggerFactory.getLogger(RetailTransferService.class);
    private final RetailTransferRepository repository;
    private final LedgerExecutionClient ledger;
    private final AccountEligibilityClient accounts;
    private final IdentityPrincipalClient identity;
    private final TransferPolicyService policies;
    private UUID feeGlAccountId;

    @org.springframework.beans.factory.annotation.Value("${transfer.fee.gl-revenue-account-id:}")
    public void setFeeGlAccountId(String configured) {
        if (configured != null && !configured.isBlank()) {
            this.feeGlAccountId = UUID.fromString(configured.trim());
        }
    }

    public RetailTransferService(RetailTransferRepository repository,
                                 LedgerExecutionClient ledger) {
        this(repository, ledger, null, null, null);
    }

    public RetailTransferService(RetailTransferRepository repository,
                                 LedgerExecutionClient ledger,
                                 AccountEligibilityClient accounts,
                                 IdentityPrincipalClient identity) {
        this(repository, ledger, accounts, identity, null);
    }

    @Autowired
    public RetailTransferService(RetailTransferRepository repository,
                                 LedgerExecutionClient ledger,
                                 AccountEligibilityClient accounts,
                                 IdentityPrincipalClient identity,
                                 TransferPolicyService policies) {
        this.repository = repository;
        this.ledger = ledger;
        this.accounts = accounts;
        this.identity = identity;
        this.policies = policies;
    }

    @Transactional
    public RetailTransferRecord submit(RetailTransferRequest request, String idempotencyKey,
                                       String actor, String correlationId) {
        return submit(request, idempotencyKey, actor, correlationId, null);
    }

    @Transactional
    public RetailTransferRecord submit(RetailTransferRequest request, String idempotencyKey,
                                       String actor, String correlationId, String accessToken) {
        validate(request);
        String businessScope = "branch:" + request.processingBranchId();
        String payloadHash = payloadHash(request);
        UUID actorUserId = null;
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new TransferExceptions.ValidationException("Idempotency-Key is required");
        }

        Optional<RetailIdempotencyRecord> replay = repository.findReplay(
                idempotencyKey, actor, businessScope, OPERATION);
        if (replay.isPresent()) {
            if (!replay.get().payloadHash().equals(payloadHash)) {
                throw new TransferExceptions.ConflictException(
                        "Idempotency-Key conflicts with a different payload");
            }
            return repository.find(replay.get().transferId())
                    .orElseThrow(() -> new TransferExceptions.NotFoundException(
                            replay.get().transferId()));
        }
        if (accessToken != null && accounts != null && identity != null) {
            var principal = identity.get(accessToken);
            if (principal == null || principal.userId() == null || principal.partyId() == null) {
                throw new TransferExceptions.ConflictException(
                        "Authenticated Identity principal is not active");
            }
            actorUserId = principal.userId();
            var source = accounts.get(request.sourceAccountId(), accessToken);
            var destination = accounts.get(request.destinationAccountId(), accessToken);
            if (source == null || destination == null) {
                throw new TransferExceptions.NotFoundException(request.sourceAccountId());
            }
            if (!principal.partyId().equals(source.partyId())
                    || !principal.partyId().equals(destination.partyId())) {
                throw new TransferExceptions.ConflictException(
                        "Retail internal transfer requires both accounts owned by the authenticated Party");
            }
            if (!"ACTIVE".equals(source.status()) || !"ACTIVE".equals(destination.status())) {
                throw new TransferExceptions.ValidationException(
                        "Source and destination accounts must be ACTIVE");
            }
            if (!"VND".equals(source.currency()) || !"VND".equals(destination.currency())) {
                throw new TransferExceptions.ValidationException(
                        "Only VND account transfers are supported");
            }
        }
        if (policies != null) {
            policies.enforceRetailLimit(request.sourceAccountId(), request.amount());
        }

        UUID transferId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        Instant now = Instant.now();
        RetailTransferRecord record = new RetailTransferRecord(
                transferId, transactionId, request.operationType(),
                request.sourceAccountId(), request.destinationAccountId(),
                request.processingBranchId(), request.amount(), "VND",
                TransferStatus.ACCEPTED, null, correlationId, now, now);
        repository.insert(record);
        repository.audit(transferId, actor, "RETAIL_SUBMIT", "ACCEPTED", correlationId);

        try {
            repository.saveIdempotency(idempotencyKey, actor, businessScope,
                    OPERATION, payloadHash, actorUserId, transferId);
            ledger.verifyServiceIdentity();
            repository.updateStatus(transferId, TransferStatus.PROCESSING, null);
            UUID journalId = postWithOptionalFee(
                    transactionId, request.sourceAccountId(),
                    request.destinationAccountId(), request.amount(),
                    idempotencyKey, correlationId);
            repository.updateStatus(transferId, TransferStatus.SETTLED, journalId);
            repository.audit(transferId, actor, "LEDGER_POST", "SETTLED", correlationId);
            emitSettledEvent(transferId, transactionId, actorUserId, correlationId);
            return repository.find(transferId).orElseThrow();
        } catch (ServiceIdentityRejectedException exception) {
            LOGGER.error("Ledger rejected service identity; failing fast without ambiguous state, "
                    + "transferId={}, correlationId={}, upstreamStatus={}",
                    transferId, correlationId, exception.statusCode(), exception);
            throw exception;
        } catch (HttpClientErrorException.UnprocessableEntity exception) {
            return fail(transferId, transactionId, actorUserId, "INSUFFICIENT_FUNDS",
                    true, actor, "LEDGER_POST", correlationId);
        } catch (HttpClientErrorException exception) {
            return fail(transferId, transactionId, actorUserId, "LEDGER_REJECTED",
                    false, actor, "LEDGER_POST", correlationId);
        } catch (ResourceAccessException | HttpServerErrorException exception) {
            markUnknown(transferId, actor, "LEDGER_POST", correlationId, exception);
            return repository.find(transferId).orElseThrow();
        } catch (DuplicateKeyException exception) {
            return repository.find(transferId).orElseThrow();
        } catch (RestClientException exception) {
            markUnknown(transferId, actor, "LEDGER_POST", correlationId, exception);
            return repository.find(transferId).orElseThrow();
        }
    }

    @Transactional(readOnly = true)
    public AccountEligibilityClient.RecipientSummaryResponse lookupRecipient(
            UUID accountId, String accessToken) {
        if (accounts == null || accessToken == null) {
            throw new TransferExceptions.NotFoundException(accountId);
        }
        AccountEligibilityClient.RecipientSummaryResponse recipient =
                accounts.getRecipientSummary(accountId, accessToken);
        if (recipient == null) {
            throw new TransferExceptions.NotFoundException(accountId);
        }
        return recipient;
    }

    @Transactional
    public RetailTransferRecord submitP2p(RetailTransferRequest request, String idempotencyKey,
                                          String actor, String correlationId, String accessToken) {
        validate(request);
        String p2pOperation = "retail-p2p-transfer";
        String businessScope = "branch:" + request.processingBranchId();
        String payloadHash = payloadHash(request);
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new TransferExceptions.ValidationException("Idempotency-Key is required");
        }

        Optional<RetailIdempotencyRecord> replay = repository.findReplay(
                idempotencyKey, actor, businessScope, p2pOperation);
        if (replay.isPresent()) {
            if (!replay.get().payloadHash().equals(payloadHash)) {
                throw new TransferExceptions.ConflictException(
                        "Idempotency-Key conflicts with a different payload");
            }
            return repository.find(replay.get().transferId())
                    .orElseThrow(() -> new TransferExceptions.NotFoundException(
                            replay.get().transferId()));
        }

        UUID actorUserId = null;
        if (accessToken != null && accounts != null && identity != null) {
            var principal = identity.get(accessToken);
            if (principal == null || principal.userId() == null || principal.partyId() == null) {
                throw new TransferExceptions.ConflictException(
                        "Authenticated Identity principal is not active");
            }
            actorUserId = principal.userId();
            var source = accounts.get(request.sourceAccountId(), accessToken);
            if (source == null) {
                throw new TransferExceptions.NotFoundException(request.sourceAccountId());
            }
            if (!principal.partyId().equals(source.partyId())) {
                throw new TransferExceptions.ConflictException(
                        "Source account must belong to the authenticated Party");
            }
            if (!"ACTIVE".equals(source.status()) || !"VND".equals(source.currency())) {
                throw new TransferExceptions.ValidationException(
                        "Source account must be ACTIVE and VND");
            }
            var recipient = accounts.getRecipientSummary(request.destinationAccountId(), accessToken);
            if (recipient == null) {
                throw new TransferExceptions.NotFoundException(request.destinationAccountId());
            }
            if (!recipient.eligible()) {
                throw new TransferExceptions.ValidationException(
                        "Destination account is not eligible for VND P2P transfer");
            }
        }
        if (policies != null) {
            policies.enforceRetailLimit(request.sourceAccountId(), request.amount());
        }

        UUID transferId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        Instant now = Instant.now();
        RetailTransferRecord record = new RetailTransferRecord(
                transferId, transactionId, request.operationType(),
                request.sourceAccountId(), request.destinationAccountId(),
                request.processingBranchId(), request.amount(), "VND",
                TransferStatus.ACCEPTED, null, correlationId, now, now);
        repository.insert(record);
        repository.audit(transferId, actor, "P2P_SUBMIT", "ACCEPTED", correlationId);

        try {
            repository.saveIdempotency(idempotencyKey, actor, businessScope,
                    p2pOperation, payloadHash, actorUserId, transferId);
            ledger.verifyServiceIdentity();
            repository.updateStatus(transferId, TransferStatus.PROCESSING, null);
            UUID journalId = postWithOptionalFee(
                    transactionId, request.sourceAccountId(),
                    request.destinationAccountId(), request.amount(),
                    idempotencyKey, correlationId);
            repository.updateStatus(transferId, TransferStatus.SETTLED, journalId);
            repository.audit(transferId, actor, "LEDGER_POST", "SETTLED", correlationId);
            emitSettledEvent(transferId, transactionId, actorUserId, correlationId);
            if (accounts != null && identity != null) {
                try {
                    AccountEligibilityClient.AccountEligibilityResponse destination =
                            accounts.get(request.destinationAccountId(), accessToken);
                    if (destination != null && destination.partyId() != null) {
                        UUID recipientUserId = identity.resolvePartyUserId(destination.partyId());
                        if (recipientUserId != null) {
                            repository.insertP2pReceivedEvent(
                                    UUID.randomUUID(), transferId, transactionId, recipientUserId,
                                    request.sourceAccountId(), request.destinationAccountId(),
                                    request.amount(), correlationId, Instant.now());
                        }
                    }
                } catch (RuntimeException exception) {
                    LOGGER.warn("P2P received notification mapping unavailable; "
                            + "transfer remains settled, transferId={}, correlationId={}",
                            transferId, correlationId);
                }
            }
            return repository.find(transferId).orElseThrow();
        } catch (ServiceIdentityRejectedException exception) {
            LOGGER.error("Ledger rejected service identity during P2P transfer, transferId={}", transferId, exception);
            throw exception;
        } catch (HttpClientErrorException.UnprocessableEntity exception) {
            return fail(transferId, transactionId, actorUserId, "INSUFFICIENT_FUNDS",
                    true, actor, "LEDGER_POST", correlationId);
        } catch (HttpClientErrorException exception) {
            return fail(transferId, transactionId, actorUserId, "LEDGER_REJECTED",
                    false, actor, "LEDGER_POST", correlationId);
        } catch (ResourceAccessException | HttpServerErrorException exception) {
            markUnknown(transferId, actor, "LEDGER_POST", correlationId, exception);
            return repository.find(transferId).orElseThrow();
        } catch (DuplicateKeyException exception) {
            return repository.find(transferId).orElseThrow();
        } catch (RestClientException exception) {
            markUnknown(transferId, actor, "LEDGER_POST", correlationId, exception);
            return repository.find(transferId).orElseThrow();
        }
    }

    @Transactional(readOnly = true)
    public RetailTransferRecord get(UUID transferId) {
        return repository.find(transferId)
                .orElseThrow(() -> new TransferExceptions.NotFoundException(transferId));
    }

    @Transactional(readOnly = true)
    public RetailTransferPageResponse listByActor(
            String actorSubject,
            UUID accountId,
            String rawStatus,
            Instant from,
            Instant to,
            int page,
            int size) {
        return listByActor(actorSubject, accountId, rawStatus, from, to, page, size, null);
    }

    @Transactional(readOnly = true)
    public RetailTransferPageResponse listByActor(
            String actorSubject,
            UUID accountId,
            String rawStatus,
            Instant from,
            Instant to,
            int page,
            int size,
            String accessToken) {
        if (page < 0 || page > 10_000) {
            throw new TransferExceptions.ValidationException("page must be between 0 and 10000");
        }
        if (size < 1 || size > 100) {
            throw new TransferExceptions.ValidationException("size must be between 1 and 100");
        }
        TransferStatus status = null;
        if (rawStatus != null && !rawStatus.isBlank()) {
            try {
                status = TransferStatus.valueOf(rawStatus.trim());
            } catch (IllegalArgumentException exception) {
                throw new TransferExceptions.ValidationException("Unsupported transfer status");
            }
            if (!RETAIL_HISTORY_STATUSES.contains(status)) {
                throw new TransferExceptions.ValidationException(
                        "Unsupported retail transfer status");
            }
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new TransferExceptions.ValidationException("from must not be after to");
        }
        int offset = page * size;
        boolean ownsFilteredAccount = false;
        if (accountId != null && accessToken != null && accounts != null && identity != null) {
            var principal = identity.get(accessToken);
            var account = accounts.get(accountId, accessToken);
            ownsFilteredAccount = principal != null && principal.partyId() != null
                    && account != null && principal.partyId().equals(account.partyId());
        }
        List<RetailTransferRecord> items = ownsFilteredAccount
                ? repository.findByActorIncludingDestinationAccount(
                        actorSubject, accountId, status, from, to, offset, size)
                : repository.findByActor(
                        actorSubject, accountId, status, from, to, offset, size);
        long total = ownsFilteredAccount
                ? repository.countByActorIncludingDestinationAccount(
                        actorSubject, accountId, status, from, to)
                : repository.countByActor(actorSubject, accountId, status, from, to);
        return new RetailTransferPageResponse(items, page, size, total);
    }

    @Transactional(readOnly = true)
    public boolean isSubmittedBy(UUID transferId, String actorSubject) {
        return repository.isSubmittedBy(transferId, actorSubject);
    }

    @Transactional
    public RetailTransferRecord reconcile(UUID transferId, String actor, String correlationId) {
        RetailTransferRecord transfer = get(transferId);
        if (transfer.status() != TransferStatus.PROCESSING && transfer.status() != TransferStatus.UNKNOWN) {
            return transfer;
        }
        if (ledger == null) {
            return transfer;
        }
        String operationKey = repository.findIdempotencyKey(transferId).orElse(null);
        if (operationKey == null) {
            return transfer;
        }
        LedgerExecutionClient.LedgerOperationResponse ledgerResult;
        try {
            ledgerResult = ledger.getByOperationKey(operationKey);
        } catch (HttpClientErrorException.NotFound exception) {
            return retryLedgerPost(transfer, operationKey, actor, correlationId);
        } catch (ResourceAccessException | HttpServerErrorException exception) {
            return transfer;
        } catch (HttpClientErrorException exception) {
            return transfer;
        }
        if (ledgerResult != null && ledgerResult.journalId() != null
                && "POSTED".equals(ledgerResult.status())) {
            return settle(transferId, ledgerResult.journalId(), actor, correlationId);
        }
        return transfer;
    }

    private RetailTransferRecord retryLedgerPost(RetailTransferRecord transfer,
                                                  String operationKey, String actor,
                                                  String correlationId) {
        try {
            UUID journalId = ledger.postInternalJournal(
                    transfer.transactionId(), transfer.sourceAccountId(),
                    transfer.destinationAccountId(), transfer.amount(),
                    operationKey, correlationId);
            return settle(transfer.transferId(), journalId, actor, correlationId);
        } catch (ResourceAccessException | HttpServerErrorException exception) {
            return transfer;
        } catch (HttpClientErrorException.UnprocessableEntity exception) {
            return fail(transfer.transferId(), transfer.transactionId(),
                    repository.findActorUserId(transfer.transferId()).orElse(null),
                    "INSUFFICIENT_FUNDS", true, actor, "LEDGER_RECONCILE", correlationId);
        } catch (HttpClientErrorException exception) {
            return fail(transfer.transferId(), transfer.transactionId(),
                    repository.findActorUserId(transfer.transferId()).orElse(null),
                    "LEDGER_REJECTED", false, actor, "LEDGER_RECONCILE", correlationId);
        }
    }

    private RetailTransferRecord fail(UUID transferId, UUID transactionId,
                                      UUID recipientUserId, String failureCode,
                                      boolean notify, String actor, String action,
                                      String correlationId) {
        if (repository.markFailed(transferId, failureCode)) {
            repository.audit(transferId, actor, action, "FAILED", correlationId);
            if (notify) {
                if (recipientUserId == null) {
                    LOGGER.warn("Transfer failure notification was not queued; "
                            + "initiating user is unavailable, transferId={}", transferId);
                } else {
                    Instant occurredAt = Instant.now();
                    repository.insertTransferFailedEvent(UUID.randomUUID(), transferId,
                            transactionId, recipientUserId, failureCode, correlationId, occurredAt);
                }
            }
        }
        return get(transferId);
    }

    private UUID postWithOptionalFee(UUID transactionId, UUID sourceAccountId,
                                     UUID destinationAccountId, BigDecimal amount,
                                     String operationKey, String correlationId) {
        if (feeGlAccountId != null && policies != null) {
            var policy = policies.findRequired("INTERNAL");
            BigDecimal fee = TransferPolicyService.calculateFee(policy, amount);
            if (fee.compareTo(BigDecimal.ZERO) > 0) {
                return ledger.postInternalJournalWithFee(
                        transactionId, sourceAccountId, destinationAccountId,
                        feeGlAccountId, amount, fee, operationKey, correlationId);
            }
        }
        return ledger.postInternalJournal(
                transactionId, sourceAccountId, destinationAccountId,
                amount, operationKey, correlationId);
    }

    private void markUnknown(UUID transferId, String actor, String action,
                                String correlationId, RuntimeException exception) {
        repository.updateStatus(transferId, TransferStatus.UNKNOWN, null);
        repository.audit(transferId, actor, action, "UNKNOWN", correlationId);
        LOGGER.warn("Ledger outcome is ambiguous; transfer marked UNKNOWN, "
                + "transferId={}, correlationId={}",
                transferId, correlationId, exception);
    }

    private RetailTransferRecord settle(UUID transferId, UUID journalId,
                                        String actor, String correlationId) {
        repository.updateStatus(transferId, TransferStatus.SETTLED, journalId);
        repository.audit(transferId, actor, "LEDGER_RECONCILE",
                "SETTLED", correlationId);
        RetailTransferRecord settled = get(transferId);
        repository.findActorUserId(transferId)
                .ifPresent(userId -> emitSettledEvent(
                        transferId, settled.transactionId(), userId, correlationId));
        return settled;
    }

    private void emitSettledEvent(UUID transferId, UUID transactionId,
                                  UUID recipientUserId, String correlationId) {
        if (recipientUserId == null) {
            return;
        }
        repository.insertTransferSettledEvent(
                UUID.randomUUID(), transferId, transactionId,
                recipientUserId, correlationId, Instant.now());
    }

    private void validate(RetailTransferRequest request) {
        if (request == null || request.operationType() == null
                || request.processingBranchId() == null
                || request.sourceAccountId() == null
                || request.destinationAccountId() == null
                || !"VND".equals(request.currency())
                || request.amount() == null
                || request.amount().compareTo(BigDecimal.ZERO) <= 0
                || request.amount().scale() > 2) {
            throw new TransferExceptions.ValidationException(
                    "operationType, branch, accounts, positive VND amount are required");
        }
        if (request.sourceAccountId().equals(request.destinationAccountId())) {
            throw new TransferExceptions.ValidationException(
                    "Source and destination accounts must differ");
        }
    }

    private String payloadHash(RetailTransferRequest request) {
        try {
            String payload = request.operationType() + "|" + request.sourceAccountId() + "|"
                    + request.destinationAccountId() + "|" + request.processingBranchId()
                    + "|" + request.amount().toPlainString() + "|VND";
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to hash retail transfer payload", exception);
        }
    }
}
