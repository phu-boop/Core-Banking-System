package com.banking.platform.payment.application;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.banking.platform.payment.domain.PaymentOutcomeRequest;
import com.banking.platform.payment.domain.PaymentRecord;
import com.banking.platform.payment.domain.PaymentStatus;
import com.banking.platform.payment.domain.SubmitPaymentRequest;
import com.banking.platform.payment.application.port.out.PaymentRepository;
import com.banking.platform.payment.application.port.out.PaymentRepository.IdempotencyRecord;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PaymentServiceTests {
    private PaymentRepository repository;
    private PaymentService service;

    @BeforeEach
    void setUp() {
        repository = mock(PaymentRepository.class);
        service = new PaymentService(repository);
    }

    @Test
    void timeoutOutcomeRemainsUnresolvedAndCreatesNoSettlement() {
        UUID paymentId = UUID.randomUUID();
        PaymentRecord payment = payment(paymentId, PaymentStatus.PENDING_SUBMISSION);
        when(repository.findForUpdate(paymentId)).thenReturn(Optional.of(payment));
        when(repository.find(paymentId)).thenReturn(Optional.of(payment));
        when(repository.updateStatusIfNotTerminal(paymentId, PaymentStatus.UNRESOLVED, null))
                .thenReturn(true);

        service.recordOutcome(paymentId,
                new PaymentOutcomeRequest("UNRESOLVED", "PROVIDER_QUERY", null, "corr"));

        verify(repository).updateStatusIfNotTerminal(paymentId, PaymentStatus.UNRESOLVED, null);
        verify(repository).recordOutcome(eq(paymentId), any(), anyString(),
                anyString(), isNull(), anyString());
    }

    @Test
    void terminalOutcomeCannotBeChanged() {
        UUID paymentId = UUID.randomUUID();
        PaymentRecord settled = payment(paymentId, PaymentStatus.SETTLED);
        when(repository.findForUpdate(paymentId)).thenReturn(Optional.of(settled));
        when(repository.outcomeExists(paymentId, "FAILED", "PROVIDER_CALLBACK", "ref"))
                .thenReturn(false);

        assertThrows(PaymentExceptions.ConflictException.class,
                () -> service.recordOutcome(paymentId,
                        new PaymentOutcomeRequest("FAILED", "PROVIDER_CALLBACK", "ref", "corr")));
        verify(repository, never()).updateStatusIfNotTerminal(any(), any(), any());
        verify(repository, never()).recordOutcome(any(), any(), anyString(),
                anyString(), any(), anyString());
    }

    @Test
    void duplicateUnresolvedOutcomeIsIdempotent() {
        UUID paymentId = UUID.randomUUID();
        PaymentRecord unresolved = payment(paymentId, PaymentStatus.UNRESOLVED);
        when(repository.findForUpdate(paymentId)).thenReturn(Optional.of(unresolved));
        when(repository.outcomeExists(paymentId, "UNRESOLVED", "PROVIDER_QUERY", null))
                .thenReturn(true);

        PaymentRecord result = service.recordOutcome(paymentId,
                new PaymentOutcomeRequest("UNRESOLVED", "PROVIDER_QUERY", null, "corr"));

        org.junit.jupiter.api.Assertions.assertEquals(unresolved, result);
        verify(repository, never()).recordOutcome(any(), any(), anyString(),
                anyString(), isNull(), anyString());
        verify(repository, never()).updateStatusIfNotTerminal(any(), any(), any());
    }

    @Test
    void concurrentTerminalTransitionRejectsStaleOutcomeWithoutSideEffects() {
        UUID paymentId = UUID.randomUUID();
        PaymentRecord pending = payment(paymentId, PaymentStatus.PENDING_SUBMISSION);
        when(repository.findForUpdate(paymentId)).thenReturn(Optional.of(pending));
        when(repository.outcomeExists(paymentId, "FAILED", "PROVIDER_CALLBACK", "ref-stale"))
                .thenReturn(false);
        when(repository.updateStatusIfNotTerminal(paymentId, PaymentStatus.FAILED, "ref-stale"))
                .thenReturn(false);

        assertThrows(PaymentExceptions.ConflictException.class,
                () -> service.recordOutcome(paymentId,
                        new PaymentOutcomeRequest("FAILED", "PROVIDER_CALLBACK", "ref-stale", "corr")));
        verify(repository, never()).recordOutcome(any(), any(), anyString(),
                anyString(), any(), anyString());
        verify(repository, never()).audit(any(), any(), anyString(), anyString(),
                any(), any(), any());
        verify(repository, never()).resolveSubmission(any());
    }

    @Test
    void onlyVndPaymentSubmissionIsAccepted() {
        SubmitPaymentRequest request = new SubmitPaymentRequest(
                UUID.randomUUID(), "dest-1", new BigDecimal("100.00"), "USD", "corr");

        assertThrows(IllegalArgumentException.class,
                () -> service.submit(request, "idem", "actor", "corr"));
    }

    @Test
    void submitPersistsOutboxIntentAndReturnsPendingBeforeProviderDispatch() {
        SubmitPaymentRequest request = new SubmitPaymentRequest(
                UUID.randomUUID(), "TIMEOUT", new BigDecimal("100.00"), "VND", "corr");

        PaymentRecord result = service.submit(request, "idem", "actor", "corr");

        org.junit.jupiter.api.Assertions.assertEquals(
                PaymentStatus.PENDING_SUBMISSION, result.status());
        verify(repository).enqueueSubmission(result.paymentId(), "actor");
    }

    @Test
    void idempotencyReplayDoesNotCreateAnotherSubmissionIntent() {
        UUID transferId = UUID.randomUUID();
        SubmitPaymentRequest request = new SubmitPaymentRequest(
                transferId, "destination", new BigDecimal("100.00"), "VND", "corr");
        PaymentRecord original = service.submit(request, "idem-replay", "actor", "corr");
        ArgumentCaptor<String> payloadHash = ArgumentCaptor.forClass(String.class);
        verify(repository).saveIdempotency(eq("idem-replay"), eq("actor"),
                eq("payment-submit"), eq(transferId.toString()),
                payloadHash.capture(), eq(original.paymentId()));
        when(repository.findIdempotency("idem-replay", "actor", "payment-submit",
                transferId.toString()))
                .thenReturn(Optional.of(new IdempotencyRecord(
                        original.paymentId(), payloadHash.getValue())));
        when(repository.find(original.paymentId())).thenReturn(Optional.of(original));

        PaymentRecord replay = service.submit(request, "idem-replay", "actor", "corr");

        org.junit.jupiter.api.Assertions.assertEquals(original, replay);
        verify(repository, times(1)).enqueueSubmission(original.paymentId(), "actor");
        verify(repository, times(1)).insert(original);
    }

    private PaymentRecord payment(UUID paymentId, PaymentStatus status) {
        Instant now = Instant.now();
        return new PaymentRecord(paymentId, UUID.randomUUID(),
                new BigDecimal("100.00"), "VND", "dest-1",
                status, null, "corr", now, now);
    }
}
