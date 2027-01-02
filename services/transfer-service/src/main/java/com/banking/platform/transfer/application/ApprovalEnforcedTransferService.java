package com.banking.platform.transfer.application;

import com.banking.platform.transfer.application.TransferExceptions.ConflictException;
import com.banking.platform.transfer.application.TransferExceptions.NotFoundException;
import com.banking.platform.transfer.domain.CorporateApprovalResponse;
import com.banking.platform.transfer.domain.SubmitTransferRequest;
import com.banking.platform.transfer.domain.TransferRecord;
import com.banking.platform.transfer.domain.TransferStatus;
import com.banking.platform.transfer.integration.CorporateApprovalClient;
import com.banking.platform.transfer.integration.PaymentSubmissionClient;
import com.banking.platform.transfer.application.port.out.TransferRepository;
import com.banking.platform.transfer.application.port.out.TransferRepository.IdempotencyRecord;
import com.banking.platform.transfer.domain.PaymentSubmissionResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

@Service
public class ApprovalEnforcedTransferService {
    private static final Logger LOGGER =
            LoggerFactory.getLogger(ApprovalEnforcedTransferService.class);

    private final TransferRepository repository;
    private final CorporateApprovalClient corporate;
    private final ExecutionAdapter executionAdapter;
    private final PaymentSubmissionClient payment;
    private final TransferPolicyService policies;

    public ApprovalEnforcedTransferService(TransferRepository repository,
                                           CorporateApprovalClient corporate,
                                           ExecutionAdapter executionAdapter) {
        this(repository, corporate, executionAdapter, null, null);
    }

    public ApprovalEnforcedTransferService(TransferRepository repository,
                                           CorporateApprovalClient corporate,
                                           ExecutionAdapter executionAdapter,
                                           PaymentSubmissionClient payment) {
        this(repository, corporate, executionAdapter, payment, null);
    }

    @Autowired
    public ApprovalEnforcedTransferService(TransferRepository repository,
                                           CorporateApprovalClient corporate,
                                           ExecutionAdapter executionAdapter,
                                           PaymentSubmissionClient payment,
                                           TransferPolicyService policies) {
        this.repository = repository;
        this.corporate = corporate;
        this.executionAdapter = executionAdapter;
        this.payment = payment;
        this.policies = policies;
    }

    @Transactional
    public TransferRecord submit(SubmitTransferRequest request, String idempotencyKey,
                                 String actor, String accessToken, String correlationId) {
        String payloadHash = payloadHash(request);
        String operation = "corporate-transfer-submit";
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            Optional<IdempotencyRecord> replay = repository.findIdempotentTransfer(
                    idempotencyKey, actor, request.organizationId(), operation);
            if (replay.isPresent()) {
                if (!replay.get().payloadHash().equals(payloadHash)) {
                    throw new ConflictException("Idempotency-Key conflicts with a different payload");
                }
                return repository.find(replay.get().transferId())
                        .orElseThrow(() -> new NotFoundException(replay.get().transferId()));
            }
        }

        if (policies != null) {
            policies.enforceCorporateLimit(
                    request.organizationId(), request.operationType(),
                    request.amount(), request.currency());
        }

        UUID transferId = UUID.randomUUID();
        Instant now = Instant.now();
        CorporateApprovalResponse approval = corporate.createRequest(
                request.organizationId(), request.operationType(), request.operationReference(),
                accessToken, correlationId);
        TransferStatus status = status(approval.status());
        TransferStatus transferStatus = status(approval.status());
        TransferRecord transfer = new TransferRecord(
                transferId, request.organizationId(), request.operationType(),
                request.operationReference(), request.amount(), request.currency(),
                approval.approvalId(), approval.policyVersion(), approval.status(),
                transferStatus, actor, correlationId, now, now);
        repository.insert(transfer);
        repository.audit(transferId, actor, "SUBMIT", approval.approvalId(),
                approval.policyVersion(), approval.status(), correlationId);
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            repository.saveIdempotency(idempotencyKey, actor, request.organizationId(),
                    operation, payloadHash, transferId);
        }
        return submitInterbankIfEligible(transfer, accessToken, actor, correlationId);
    }

    @Transactional(readOnly = true)
    public TransferRecord get(UUID transferId) {
        return repository.find(transferId).orElseThrow(() -> new NotFoundException(transferId));
    }

    @Transactional(readOnly = true)
    public TransferPageResponse listByOrganization(
            UUID organizationId, String rawStatus, int page, int size) {
        if (organizationId == null) {
            throw new TransferExceptions.ValidationException("organizationId is required");
        }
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
        }
        int offset = page * size;
        List<TransferRecord> items = repository.findByOrganization(organizationId, status, offset, size);
        long total = repository.countByOrganization(organizationId, status);
        return new TransferPageResponse(items, page, size, total);
    }

    public record TransferPageResponse(
            List<TransferRecord> items, int page, int size, long total) {
    }

    @Transactional
    public TransferRecord refreshApproval(UUID organizationId, UUID transferId,
                                          String accessToken, String actor, String correlationId) {
        TransferRecord transfer = get(transferId);
        if (transfer.status() == TransferStatus.REJECTED
                || transfer.status() == TransferStatus.EXECUTION_REQUESTED
                || transfer.status() == TransferStatus.PENDING_INTERBANK
                || transfer.status() == TransferStatus.UNRESOLVED_INTERBANK
                || transfer.status() == TransferStatus.INTERBANK_SETTLED
                || transfer.status() == TransferStatus.INTERBANK_FAILED) {
            return transfer;
        }
        CorporateApprovalResponse approval = corporate.getRequest(
                organizationId, transfer.approvalRequestId(), accessToken, correlationId);
        TransferStatus status = status(approval.status());
        repository.updateApproval(transfer.transferId(), approval.approvalId(),
                approval.policyVersion(), approval.status(), status);
        repository.audit(transfer.transferId(), actor, "REFRESH_APPROVAL",
                approval.approvalId(), approval.policyVersion(), approval.status(), correlationId);
        TransferRecord updated = get(transfer.transferId());
        return submitInterbankIfEligible(updated, accessToken, actor, correlationId);
    }

    private TransferRecord submitInterbankIfEligible(TransferRecord transfer,
                                                     String accessToken,
                                                     String actor,
                                                     String correlationId) {
        if (transfer.status() != TransferStatus.APPROVED
                || !"INTERBANK".equalsIgnoreCase(transfer.operationType())
                || payment == null
                || transfer.paymentRequestId() != null) {
            return transfer;
        }
        UUID transferId = transfer.transferId();
        String idempotencyKey = "transfer:" + transferId + ":payment-submit";
        try {
            PaymentSubmissionResponse submission = payment.submit(
                    transferId, transfer.operationReference(), transfer.amount(),
                    transfer.currency(), idempotencyKey, accessToken, correlationId);
            if (submission == null || submission.paymentId() == null) {
                LOGGER.warn("Interbank payment submission returned empty response; transferId={}",
                        transferId);
                repository.updatePayment(transferId, null, "UNRESOLVED_SUBMISSION",
                        TransferStatus.UNRESOLVED_INTERBANK);
                repository.audit(transferId, actor, "SUBMIT_INTERBANK",
                        transfer.approvalRequestId(), transfer.approvalPolicyVersion(),
                        "UNRESOLVED_INTERBANK:EMPTY_RESPONSE", correlationId);
                return repository.find(transferId).orElse(transfer);
            }
            TransferStatus nextStatus = switch (submission.status()) {
                case "SETTLED" -> TransferStatus.INTERBANK_SETTLED;
                case "FAILED" -> TransferStatus.INTERBANK_FAILED;
                case "UNRESOLVED" -> TransferStatus.UNRESOLVED_INTERBANK;
                default -> TransferStatus.PENDING_INTERBANK;
            };
            repository.updatePayment(transferId, submission.paymentId(),
                    submission.status(), nextStatus);
            repository.audit(transferId, actor, "SUBMIT_INTERBANK",
                    transfer.approvalRequestId(), transfer.approvalPolicyVersion(),
                    nextStatus.name() + ":" + submission.status(), correlationId);
            return repository.find(transferId).orElse(transfer);
        } catch (HttpClientErrorException ex) {
            if (ex.getStatusCode().value() == HttpStatus.REQUEST_TIMEOUT.value()
                    || ex.getStatusCode().value() == HttpStatus.TOO_MANY_REQUESTS.value()) {
                LOGGER.warn("Interbank payment submission outcome unknown (HTTP {}); transferId={}",
                        ex.getStatusCode().value(), transferId);
                repository.updatePayment(transferId, null, "UNRESOLVED_SUBMISSION",
                        TransferStatus.UNRESOLVED_INTERBANK);
                repository.audit(transferId, actor, "SUBMIT_INTERBANK",
                        transfer.approvalRequestId(), transfer.approvalPolicyVersion(),
                        "UNRESOLVED_INTERBANK:HTTP_" + ex.getStatusCode().value(), correlationId);
                return repository.find(transferId).orElse(transfer);
            }
            LOGGER.warn("Interbank payment submission rejected (HTTP {}); transferId={}",
                    ex.getStatusCode().value(), transferId);
            repository.audit(transferId, actor, "SUBMIT_INTERBANK_REJECTED",
                    transfer.approvalRequestId(), transfer.approvalPolicyVersion(),
                    "HTTP_" + ex.getStatusCode().value(), correlationId);
            return repository.find(transferId).orElse(transfer);
        } catch (RestClientException ex) {
            LOGGER.warn("Interbank payment submission outcome is unresolved; transferId={}",
                    transferId, ex);
            repository.updatePayment(transferId, null, "UNRESOLVED_SUBMISSION",
                    TransferStatus.UNRESOLVED_INTERBANK);
            repository.audit(transferId, actor, "SUBMIT_INTERBANK",
                    transfer.approvalRequestId(), transfer.approvalPolicyVersion(),
                    "UNRESOLVED_INTERBANK:OUTCOME_UNKNOWN", correlationId);
            return repository.find(transferId).orElse(transfer);
        }
    }

    @Transactional
    public TransferRecord refreshPayment(UUID transferId, String accessToken,
                                         String actor, String correlationId) {
        TransferRecord transfer = get(transferId);
        if (transfer.paymentRequestId() == null || payment == null) {
            return transfer;
        }
        com.banking.platform.transfer.domain.PaymentSubmissionResponse response =
                payment.get(transfer.paymentRequestId(), accessToken, correlationId);
        TransferStatus status = switch (response.status()) {
            case "SETTLED" -> TransferStatus.INTERBANK_SETTLED;
            case "FAILED" -> TransferStatus.INTERBANK_FAILED;
            case "UNRESOLVED" -> TransferStatus.UNRESOLVED_INTERBANK;
            default -> TransferStatus.PENDING_INTERBANK;
        };
        repository.updatePayment(transferId, transfer.paymentRequestId(),
                response.status(), status);
        repository.audit(transferId, actor, "REFRESH_PAYMENT",
                transfer.approvalRequestId(), transfer.approvalPolicyVersion(),
                "PAYMENT:" + response.status(), correlationId);
        return get(transferId);
    }

    @Transactional
    public TransferRecord requestExecution(UUID transferId, String actor, String correlationId) {
        TransferRecord transfer = get(transferId);
        if (transfer.status() != TransferStatus.APPROVED) {
            throw new ConflictException("Transfer execution requires APPROVED status");
        }
        executionAdapter.requestExecution(transfer);
        repository.updateApproval(transfer.transferId(), transfer.approvalRequestId(),
                transfer.approvalPolicyVersion(), transfer.approvalStatus(),
                TransferStatus.EXECUTION_REQUESTED);
        repository.audit(transfer.transferId(), actor, "REQUEST_EXECUTION",
                transfer.approvalRequestId(), transfer.approvalPolicyVersion(),
                "EXECUTION_REQUESTED", correlationId);
        return get(transfer.transferId());
    }

    @Transactional
    public void cancel(UUID transferId) {
        TransferRecord transfer = get(transferId);
        if (transfer.status() == TransferStatus.REJECTED
                || transfer.status() == TransferStatus.EXECUTION_REQUESTED) {
            throw new ConflictException("Transfer cancellation is not supported in this state");
        }
        throw new UnsupportedOperationException("Transfer cancellation is outside the current approval slice");
    }

    private TransferStatus status(String approvalStatus) {
        return switch (approvalStatus) {
            case "APPROVED" -> TransferStatus.APPROVED;
            case "REJECTED" -> TransferStatus.REJECTED;
            default -> TransferStatus.PENDING_APPROVAL;
        };
    }

    private String payloadHash(SubmitTransferRequest request) {
        try {
            String payload = request.organizationId() + "|" + request.operationType() + "|"
                    + request.operationReference() + "|" + request.amount() + "|" + request.currency();
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to hash transfer payload", ex);
        }
    }
}
