package com.banking.platform.payment.application;

import com.banking.platform.payment.application.port.out.PaymentRepository;
import com.banking.platform.payment.application.port.out.PaymentRepository.SubmissionDispatch;
import com.banking.platform.payment.application.port.out.InterbankProvider;
import com.banking.platform.payment.application.port.out.InterbankProvider.ProviderSubmissionResponse;
import com.banking.platform.payment.domain.PaymentStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "payment.outbox.enabled", havingValue = "true",
        matchIfMissing = true)
public class PaymentSubmissionDispatcher {
    private static final Logger LOGGER =
            LoggerFactory.getLogger(PaymentSubmissionDispatcher.class);

    private final PaymentRepository repository;
    private final InterbankProvider provider;
    private final long leaseDurationMillis;

    public PaymentSubmissionDispatcher(
            PaymentRepository repository,
            InterbankProvider provider,
            @Value("${payment.outbox.lease-duration-ms:120000}") long leaseDurationMillis) {
        if (leaseDurationMillis <= 0) {
            throw new IllegalArgumentException("Outbox lease duration must be positive");
        }
        this.repository = repository;
        this.provider = provider;
        this.leaseDurationMillis = leaseDurationMillis;
    }

    @Scheduled(fixedDelayString = "${payment.outbox.poll-delay-ms:1000}")
    public void dispatchPending() {
        Instant now = Instant.now();
        int expired = repository.markExpiredSubmissionsForReconciliation(now);
        if (expired > 0) {
            LOGGER.error("{} expired payment dispatch(es) were held for reconciliation", expired);
        }
        repository.claimNextSubmission(UUID.randomUUID(), now,
                        now.plus(Duration.ofMillis(leaseDurationMillis)))
                .ifPresent(this::submit);
    }

    private void submit(SubmissionDispatch dispatch) {
        try {
            ProviderSubmissionResponse response =
                    provider.submit(dispatch.paymentId(),
                            dispatch.destinationReference(), dispatch.amount(),
                            dispatch.currency(), dispatch.correlationId());
            String responseStatus = response.status();
            PaymentStatus status = switch (responseStatus) {
                case "PENDING_SUBMISSION" -> PaymentStatus.PENDING_SUBMISSION;
                case "FAILED" -> PaymentStatus.FAILED;
                case "UNRESOLVED" -> PaymentStatus.UNRESOLVED;
                default -> {
                    LOGGER.error("Provider returned unsupported submission status for payment {}",
                            dispatch.paymentId());
                    yield PaymentStatus.UNRESOLVED;
                }
            };
            String outcomeSource = switch (responseStatus) {
                case "PENDING_SUBMISSION" -> null;
                case "FAILED", "UNRESOLVED" -> "INTERBANK_PROVIDER";
                default -> "INVALID_PROVIDER_RESPONSE";
            };
            repository.recordSubmissionResult(dispatch, status, outcomeSource,
                    response.providerReference());
        } catch (RuntimeException exception) {
            repository.recordSubmissionResult(dispatch, PaymentStatus.UNRESOLVED,
                    "PROVIDER_SUBMISSION_OUTCOME_UNKNOWN", null);
            LOGGER.error("Payment provider submission outcome is unresolved for payment {}",
                    dispatch.paymentId(), exception);
        }
    }
}
