package com.banking.platform.notification.application;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.banking.platform.notification.application.port.out.NotificationDeliveryPort;
import com.banking.platform.notification.application.port.out.NotificationDeliveryPort.DeliveryResult;
import com.banking.platform.notification.application.port.out.NotificationRepository;
import com.banking.platform.notification.application.port.out.NotificationRepository.DeliveryDispatch;
import com.banking.platform.notification.domain.NotificationRecord;
import com.banking.platform.notification.domain.NotificationStatus;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NotificationDeliveryDispatcherTests {
    private NotificationRepository repository;
    private NotificationDeliveryPort deliveryPort;
    private NotificationDeliveryDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        repository = mock(NotificationRepository.class);
        deliveryPort = mock(NotificationDeliveryPort.class);
        dispatcher = new NotificationDeliveryDispatcher(repository, deliveryPort, 120_000);
    }

    @Test
    void recordsProviderDeliveryResult() {
        DeliveryDispatch dispatch = dispatch();
        when(repository.claimNextDelivery(any(), any(), any()))
                .thenReturn(Optional.of(dispatch));
        when(deliveryPort.deliver(dispatch.notification()))
                .thenReturn(new DeliveryResult(
                        NotificationStatus.DELIVERED, "provider-ref", null));

        dispatcher.dispatchPending();

        verify(repository).recordDeliveryResult(dispatch,
                NotificationStatus.DELIVERED, "provider-ref", null);
    }

    @Test
    void holdsAmbiguousProviderExceptionForReconciliation() {
        DeliveryDispatch dispatch = dispatch();
        when(repository.claimNextDelivery(any(), any(), any()))
                .thenReturn(Optional.of(dispatch));
        when(deliveryPort.deliver(dispatch.notification()))
                .thenThrow(new IllegalStateException("provider unavailable"));

        dispatcher.dispatchPending();

        verify(repository).recordDeliveryResult(dispatch,
                NotificationStatus.UNRESOLVED, null, "DELIVERY_OUTCOME_UNKNOWN");
    }

    private DeliveryDispatch dispatch() {
        Instant now = Instant.now();
        return new DeliveryDispatch(new NotificationRecord(
                UUID.randomUUID(), "key", "recipient", "template", "EMAIL",
                "correlation", NotificationStatus.REQUESTED, now, now), UUID.randomUUID());
    }
}
