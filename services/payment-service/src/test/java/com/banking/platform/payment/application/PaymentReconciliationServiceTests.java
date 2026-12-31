package com.banking.platform.payment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.banking.platform.payment.application.port.out.InterbankProvider;
import com.banking.platform.payment.domain.PaymentOutcomeRequest;
import com.banking.platform.payment.domain.PaymentRecord;
import com.banking.platform.payment.domain.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PaymentReconciliationServiceTests {
    private PaymentService paymentService;
    private InterbankProvider provider;
    private PaymentReconciliationService reconciliation;

    @BeforeEach
    void setUp() {
        paymentService = mock(PaymentService.class);
        provider = mock(InterbankProvider.class);
        reconciliation = new PaymentReconciliationService(paymentService, provider);
    }

    @Test
    void resolvesUnresolvedPaymentWhenProviderLaterReportsSettled() {
        UUID paymentId = UUID.randomUUID();
        PaymentRecord unresolved = record(paymentId, PaymentStatus.UNRESOLVED, null);
        PaymentRecord settled = record(paymentId, PaymentStatus.SETTLED, "provider-ref-123");
        when(paymentService.get(paymentId)).thenReturn(unresolved);
        when(provider.query(paymentId, null, "corr-reconcile"))
                .thenReturn(new InterbankProvider.PaymentOutcomeResponse("SETTLED", "provider-ref-123"));
        when(paymentService.recordOutcome(any(), any())).thenReturn(settled);

        PaymentRecord result = reconciliation.reconcile(paymentId, "corr-reconcile");

        assertThat(result.status()).isEqualTo(PaymentStatus.SETTLED);
        ArgumentCaptor<PaymentOutcomeRequest> captor =
                ArgumentCaptor.forClass(PaymentOutcomeRequest.class);
        verify(paymentService).recordOutcome(org.mockito.ArgumentMatchers.eq(paymentId), captor.capture());
        assertThat(captor.getValue().outcome()).isEqualTo("SETTLED");
        assertThat(captor.getValue().outcomeSource()).isEqualTo("MOCK_PROVIDER_QUERY");
        assertThat(captor.getValue().providerReference()).isEqualTo("provider-ref-123");
        assertThat(captor.getValue().correlationId()).isEqualTo("corr-reconcile");
    }

    @Test
    void keepsPaymentUnresolvedWhenProviderHasNoVerdict() {
        UUID paymentId = UUID.randomUUID();
        when(paymentService.get(paymentId))
                .thenReturn(record(paymentId, PaymentStatus.UNRESOLVED, "old-ref"));
        when(provider.query(paymentId, "old-ref", "corr-reconcile"))
                .thenReturn(new InterbankProvider.PaymentOutcomeResponse("UNRESOLVED", "old-ref"));

        reconciliation.reconcile(paymentId, "corr-reconcile");

        ArgumentCaptor<PaymentOutcomeRequest> captor =
                ArgumentCaptor.forClass(PaymentOutcomeRequest.class);
        verify(paymentService).recordOutcome(org.mockito.ArgumentMatchers.eq(paymentId), captor.capture());
        assertThat(captor.getValue().outcome()).isEqualTo("UNRESOLVED");
        assertThat(captor.getValue().outcomeSource()).isEqualTo("MOCK_PROVIDER_QUERY");
    }

    @Test
    void resolvesUnresolvedPaymentWhenProviderLaterReportsFailed() {
        UUID paymentId = UUID.randomUUID();
        when(paymentService.get(paymentId))
                .thenReturn(record(paymentId, PaymentStatus.UNRESOLVED, null));
        when(provider.query(paymentId, null, "corr-reconcile"))
                .thenReturn(new InterbankProvider.PaymentOutcomeResponse("FAILED", "provider-ref-456"));

        reconciliation.reconcile(paymentId, "corr-reconcile");

        ArgumentCaptor<PaymentOutcomeRequest> captor =
                ArgumentCaptor.forClass(PaymentOutcomeRequest.class);
        verify(paymentService).recordOutcome(org.mockito.ArgumentMatchers.eq(paymentId), captor.capture());
        assertThat(captor.getValue().outcome()).isEqualTo("FAILED");
        assertThat(captor.getValue().providerReference()).isEqualTo("provider-ref-456");
    }

    private PaymentRecord record(UUID paymentId, PaymentStatus status, String providerReference) {
        Instant now = Instant.now();
        return new PaymentRecord(paymentId, UUID.randomUUID(), new BigDecimal("100.00"), "VND",
                "TIMEOUT", status, providerReference, "corr", now, now);
    }
}
