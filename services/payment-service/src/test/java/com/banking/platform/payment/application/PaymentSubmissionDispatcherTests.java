package com.banking.platform.payment.application;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.banking.platform.payment.application.port.out.InterbankProvider;
import com.banking.platform.payment.application.port.out.InterbankProvider.ProviderSubmissionResponse;
import com.banking.platform.payment.application.port.out.PaymentRepository;
import com.banking.platform.payment.application.port.out.PaymentRepository.SubmissionDispatch;
import com.banking.platform.payment.domain.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PaymentSubmissionDispatcherTests {
    private PaymentRepository repository;
    private InterbankProvider provider;
    private PaymentSubmissionDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        repository = mock(PaymentRepository.class);
        provider = mock(InterbankProvider.class);
        dispatcher = new PaymentSubmissionDispatcher(repository, provider, 120_000);
    }

    @Test
    void dispatchesClaimedPaymentAndPersistsProviderResponse() {
        SubmissionDispatch dispatch = dispatch();
        when(repository.claimNextSubmission(any(), any(), any()))
                .thenReturn(Optional.of(dispatch));
        when(provider.submit(dispatch.paymentId(), dispatch.destinationReference(),
                dispatch.amount(), dispatch.currency(), dispatch.correlationId()))
                .thenReturn(new ProviderSubmissionResponse("PENDING_SUBMISSION", "provider-ref"));

        dispatcher.dispatchPending();

        verify(repository).recordSubmissionResult(dispatch,
                PaymentStatus.PENDING_SUBMISSION, null, "provider-ref");
    }

    @Test
    void holdsProviderExceptionsForReconciliationWithoutRetrying() {
        SubmissionDispatch dispatch = dispatch();
        when(repository.claimNextSubmission(any(), any(), any()))
                .thenReturn(Optional.of(dispatch));
        when(provider.submit(dispatch.paymentId(), dispatch.destinationReference(),
                dispatch.amount(), dispatch.currency(), dispatch.correlationId()))
                .thenThrow(new IllegalStateException("provider unavailable"));

        dispatcher.dispatchPending();

        verify(repository).recordSubmissionResult(dispatch, PaymentStatus.UNRESOLVED,
                "PROVIDER_SUBMISSION_OUTCOME_UNKNOWN", null);
        verify(repository, times(1)).claimNextSubmission(any(), any(), any());
    }

    private SubmissionDispatch dispatch() {
        return new SubmissionDispatch(UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("100.00"), "VND", "destination", "correlation",
                "actor", UUID.randomUUID());
    }
}
