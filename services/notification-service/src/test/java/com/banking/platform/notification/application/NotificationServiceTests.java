package com.banking.platform.notification.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.banking.platform.notification.domain.NotificationAttempt;
import com.banking.platform.notification.domain.NotificationRecord;
import com.banking.platform.notification.domain.NotificationRequest;
import com.banking.platform.notification.domain.NotificationStatus;
import com.banking.platform.notification.application.port.out.NotificationRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NotificationServiceTests {
    private NotificationRepository repository;
    private NotificationService service;

    @BeforeEach
    void setUp() {
        repository = mock(NotificationRepository.class);
        service = new NotificationService(repository);
    }

    @Test
    void duplicateRequestReplaysExistingNotification() {
        NotificationRequest request = request();
        NotificationRecord existing = record(NotificationStatus.REQUESTED);
        when(repository.findByKey(request.notificationKey()))
                .thenReturn(Optional.of(existing));

        NotificationRecord result = service.request(request);

        assertEquals(existing, result);
        verify(repository, never()).insert(request);
    }

    @Test
    void terminalDeliveryIsNotAttemptedAgain() {
        NotificationRecord delivered = record(NotificationStatus.DELIVERED);
        when(repository.find(delivered.notificationId())).thenReturn(delivered);

        NotificationRecord result = service.deliver(delivered.notificationId());

        assertEquals(delivered, result);
        verify(repository).enqueueDelivery(delivered.notificationId());
    }

    @Test
    void requestedDeliveryIsQueuedAndReturnsBeforeProviderDispatch() {
        NotificationRecord requested = record(NotificationStatus.REQUESTED);
        when(repository.find(requested.notificationId())).thenReturn(requested);

        NotificationRecord result = service.deliver(requested.notificationId());

        assertEquals(NotificationStatus.REQUESTED, result.status());
        verify(repository).enqueueDelivery(requested.notificationId());
    }

    @Test
    void requiredFieldsAreValidated() {
        assertThrows(IllegalArgumentException.class,
                () -> service.request(new NotificationRequest(
                        "", "recipient", "template", "EMAIL", "")));
    }

    private NotificationRequest request() {
        return new NotificationRequest(
                "notify-1", "recipient-1", "TRANSFER_COMPLETED",
                "EMAIL", "corr-1");
    }

    private NotificationRecord record(NotificationStatus status) {
        Instant now = Instant.now();
        return new NotificationRecord(UUID.randomUUID(), "notify-1",
                "recipient-1", "TRANSFER_COMPLETED", "EMAIL",
                "corr-1", status, now, now);
    }
}
