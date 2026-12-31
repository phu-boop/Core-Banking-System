package com.banking.platform.payment.application.port.out;

import com.banking.platform.payment.domain.PaymentRecord;
import com.banking.platform.payment.domain.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository {
    void insert(PaymentRecord payment);

    Optional<PaymentRecord> find(UUID paymentId);

    Optional<PaymentRecord> findForUpdate(UUID paymentId);

    Optional<IdempotencyRecord> findIdempotency(
            String key, String actor, String operation, String businessScope);

    void saveIdempotency(String key, String actor, String operation, String businessScope,
                         String payloadHash, UUID paymentId);

    void enqueueSubmission(UUID paymentId, String actor);

    Optional<SubmissionDispatch> claimNextSubmission(
            UUID claimToken, Instant now, Instant leaseExpiresAt);

    int markExpiredSubmissionsForReconciliation(Instant now);

    boolean recordSubmissionResult(SubmissionDispatch dispatch, PaymentStatus status,
                                   String outcomeSource, String providerReference);

    void resolveSubmission(UUID paymentId);

    void updateStatus(UUID paymentId, PaymentStatus status, String providerReference);

    boolean updateStatusIfNotTerminal(
            UUID paymentId, PaymentStatus status, String providerReference);

    void recordOutcome(UUID paymentId, UUID outcomeId, String outcome,
                       String outcomeSource, String providerReference, String correlationId);

    void audit(UUID paymentId, String actor, String action, String result,
               String outcomeSource, String providerReference, String correlationId);

    boolean outcomeExists(UUID paymentId, String outcome, String outcomeSource,
                          String providerReference);

    record IdempotencyRecord(UUID paymentId, String payloadHash) {
    }

    record SubmissionDispatch(UUID paymentId, UUID transferId, BigDecimal amount,
                              String currency, String destinationReference,
                              String correlationId, String actor, UUID claimToken) {
    }
}
