package com.banking.platform.transfer.application;

import com.banking.platform.transfer.domain.RetailTransferRecord;
import com.banking.platform.transfer.domain.RetailTransferRequest;
import com.banking.platform.transfer.domain.TransferStatus;
import com.banking.platform.transfer.integration.LedgerExecutionClient;
import com.banking.platform.transfer.integration.AccountEligibilityClient;
import com.banking.platform.transfer.integration.IdentityPrincipalClient;
import com.banking.platform.transfer.application.port.out.RetailTransferRepository;
import com.banking.platform.transfer.application.port.out.RetailTransferRepository.RetailIdempotencyRecord;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.beans.factory.annotation.Autowired;

@Service
public class RetailTransferService {
    private static final String OPERATION = "retail-internal-transfer";
    private final RetailTransferRepository repository;
    private final LedgerExecutionClient ledger;
    private final AccountEligibilityClient accounts;
    private final IdentityPrincipalClient identity;

    public RetailTransferService(RetailTransferRepository repository,
                                 LedgerExecutionClient ledger) {
        this(repository, ledger, null, null);
    }

    @Autowired
    public RetailTransferService(RetailTransferRepository repository,
                                 LedgerExecutionClient ledger,
                                 AccountEligibilityClient accounts,
                                 IdentityPrincipalClient identity) {
        this.repository = repository;
        this.ledger = ledger;
        this.accounts = accounts;
        this.identity = identity;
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
            if (principal == null || principal.partyId() == null) {
                throw new TransferExceptions.ConflictException(
                        "Authenticated Identity principal is not active");
            }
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

        UUID transferId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        Instant now = Instant.now();
        RetailTransferRecord record = new RetailTransferRecord(
                transferId, transactionId, request.operationType(),
                request.sourceAccountId(), request.destinationAccountId(),
                request.processingBranchId(), request.amount(), "VND",
                TransferStatus.ACCEPTED, null, correlationId, now, now);
        repository.insert(record);
        repository.saveIdempotency(idempotencyKey, actor, businessScope,
                OPERATION, payloadHash, transferId);
        repository.audit(transferId, actor, "RETAIL_SUBMIT", "ACCEPTED", correlationId);

        try {
            repository.updateStatus(transferId, TransferStatus.PROCESSING, null);
            UUID journalId = ledger.postInternalJournal(
                    transactionId, request.sourceAccountId(),
                    request.destinationAccountId(), request.amount(),
                    idempotencyKey, correlationId);
            repository.updateStatus(transferId, TransferStatus.SETTLED, journalId);
            repository.audit(transferId, actor, "LEDGER_POST", "SETTLED", correlationId);
            return repository.find(transferId).orElseThrow();
        } catch (ResourceAccessException exception) {
            repository.updateStatus(transferId, TransferStatus.PROCESSING, null);
            repository.audit(transferId, actor, "LEDGER_POST", "PROCESSING", correlationId);
            return repository.find(transferId).orElseThrow();
        } catch (DuplicateKeyException exception) {
            return repository.find(transferId).orElseThrow();
        } catch (RuntimeException exception) {
            repository.updateStatus(transferId, TransferStatus.FAILED, null);
            repository.audit(transferId, actor, "LEDGER_POST", "FAILED", correlationId);
            return repository.find(transferId).orElseThrow();
        }
    }

    @Transactional(readOnly = true)
    public RetailTransferRecord get(UUID transferId) {
        return repository.find(transferId)
                .orElseThrow(() -> new TransferExceptions.NotFoundException(transferId));
    }

    @Transactional(readOnly = true)
    public boolean isSubmittedBy(UUID transferId, String actorSubject) {
        return repository.isSubmittedBy(transferId, actorSubject);
    }

    @Transactional
    public RetailTransferRecord reconcile(UUID transferId, String actor, String correlationId) {
        RetailTransferRecord transfer = get(transferId);
        if (transfer.status() != TransferStatus.PROCESSING) {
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
        } catch (ResourceAccessException exception) {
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
        } catch (HttpClientErrorException.BadRequest
                 | HttpClientErrorException.UnprocessableEntity exception) {
            repository.updateStatus(transfer.transferId(), TransferStatus.FAILED, null);
            repository.audit(transfer.transferId(), actor, "LEDGER_RECONCILE",
                    "FAILED", correlationId);
            return get(transfer.transferId());
        }
    }

    private RetailTransferRecord settle(UUID transferId, UUID journalId,
                                        String actor, String correlationId) {
        repository.updateStatus(transferId, TransferStatus.SETTLED, journalId);
        repository.audit(transferId, actor, "LEDGER_RECONCILE",
                "SETTLED", correlationId);
        return get(transferId);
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
