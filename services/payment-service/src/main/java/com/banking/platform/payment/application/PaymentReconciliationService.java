package com.banking.platform.payment.application;

import com.banking.platform.payment.application.port.out.InterbankProvider;
import com.banking.platform.payment.domain.PaymentOutcomeRequest;
import com.banking.platform.payment.domain.PaymentRecord;
import org.springframework.stereotype.Service;

@Service
public class PaymentReconciliationService {
    private final PaymentService paymentService;
    private final InterbankProvider provider;

    public PaymentReconciliationService(PaymentService paymentService,
                                        InterbankProvider provider) {
        this.paymentService = paymentService;
        this.provider = provider;
    }

    public PaymentRecord reconcile(java.util.UUID paymentId, String correlationId) {
        PaymentRecord payment = paymentService.get(paymentId);
        InterbankProvider.PaymentOutcomeResponse outcome =
                provider.query(paymentId, payment.providerReference(), correlationId);
        return paymentService.recordOutcome(paymentId, new PaymentOutcomeRequest(
                outcome.outcome(), "MOCK_PROVIDER_QUERY",
                outcome.providerReference(), correlationId));
    }
}
