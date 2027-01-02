package com.banking.platform.notification.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.banking.platform.notification.application.port.out.NotificationRepository;
import com.banking.platform.notification.domain.NotificationRequest;
import com.banking.platform.notification.domain.TransferFailedEvent;
import com.banking.platform.notification.domain.TransferSettledEvent;
import com.banking.platform.notification.domain.P2pReceivedEvent;
import com.banking.platform.notification.integration.TransferFailedEventListener;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class TransferSettledEventTests {
    private static final ObjectMapper MAPPER = new ObjectMapper().findAndRegisterModules();

    @Test
    void recordsSettledNotificationIdempotentlyForInbox() {
        NotificationRepository repository = mock(NotificationRepository.class);
        UUID eventId = UUID.randomUUID();
        UUID transferId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Instant now = Instant.parse("2027-01-02T07:00:00Z");
        when(repository.recordTransferSettled(
                eq(eventId), eq("transfer-settled-inbox-v1"), eq("TransferSettled"),
                any(NotificationRequest.class), eq(transferId), eq(now)))
                .thenReturn(true);

        boolean recorded = new NotificationService(repository).recordTransferSettled(
                new TransferSettledEvent(
                        eventId, "TransferSettled", 1, now,
                        transferId, transactionId, userId, "corr-settled"));

        assertThat(recorded).isTrue();
        ArgumentCaptor<NotificationRequest> captor = ArgumentCaptor.forClass(NotificationRequest.class);
        verify(repository).recordTransferSettled(
                eq(eventId), eq("transfer-settled-inbox-v1"), eq("TransferSettled"),
                captor.capture(), eq(transferId), eq(now));
        assertThat(captor.getValue().notificationKey()).isEqualTo("transfer-settled:" + transferId);
        assertThat(captor.getValue().recipientRef()).isEqualTo(userId.toString());
        assertThat(captor.getValue().templateCode()).isEqualTo("TRANSFER_SETTLED");
        assertThat(captor.getValue().channel()).isEqualTo("IN_APP");
    }

    @Test
    void rejectsInvalidSettledEvent() {
        NotificationRepository repository = mock(NotificationRepository.class);
        assertThatThrownBy(() -> new NotificationService(repository).recordTransferSettled(
                new TransferSettledEvent(
                        UUID.randomUUID(), "TransferSettled", 2, Instant.now(),
                        UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "corr")))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void listenerRoutesTransferSettledAndTransferFailedEvents() throws Exception {
        NotificationService notificationService = mock(NotificationService.class);
        TransferFailedEventListener listener = new TransferFailedEventListener(MAPPER, notificationService);

        P2pReceivedEvent received = new P2pReceivedEvent(
                UUID.randomUUID(), "P2PReceived", 1, Instant.parse("2027-01-02T06:59:00Z"),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("50000.00"), "corr-p");
        listener.receive(MAPPER.writeValueAsString(received));
        ArgumentCaptor<P2pReceivedEvent> p2pCaptor = ArgumentCaptor.forClass(P2pReceivedEvent.class);
        verify(notificationService).recordP2pReceived(p2pCaptor.capture());
        assertThat(p2pCaptor.getValue().eventId()).isEqualTo(received.eventId());
        assertThat(p2pCaptor.getValue().amount().compareTo(received.amount())).isZero();

        TransferSettledEvent settled = new TransferSettledEvent(
                UUID.randomUUID(), "TransferSettled", 1, Instant.parse("2027-01-02T07:00:00Z"),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "corr-s");
        listener.receive(MAPPER.writeValueAsString(settled));
        verify(notificationService).recordTransferSettled(settled);

        TransferFailedEvent failed = new TransferFailedEvent(
                UUID.randomUUID(), "TransferFailed", 1, Instant.parse("2027-01-02T07:01:00Z"),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "INSUFFICIENT_FUNDS", "corr-f");
        listener.receive(MAPPER.writeValueAsString(failed));
        verify(notificationService).recordTransferFailed(failed);
    }

    @Test
    void recordsP2pReceivedNotificationForRecipient() {
        NotificationRepository repository = mock(NotificationRepository.class);
        NotificationService service = new NotificationService(repository);
        P2pReceivedEvent event = new P2pReceivedEvent(
                UUID.randomUUID(),
                "P2PReceived",
                1,
                Instant.parse("2027-01-02T08:00:00Z"),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                new BigDecimal("250000.00"),
                "corr-p2p");
        when(repository.recordP2pReceived(event)).thenReturn(true);

        assertThat(service.recordP2pReceived(event)).isTrue();
        verify(repository).recordP2pReceived(event);
    }

    @Test
    void rejectsInvalidP2pReceivedEvent() {
        NotificationRepository repository = mock(NotificationRepository.class);
        NotificationService service = new NotificationService(repository);
        P2pReceivedEvent event = new P2pReceivedEvent(
                UUID.randomUUID(), "P2PReceived", 1, Instant.now(),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), BigDecimal.ZERO, "");

        assertThatThrownBy(() -> service.recordP2pReceived(event))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(repository);
    }
}
