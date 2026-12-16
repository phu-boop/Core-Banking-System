package com.banking.platform.transfer.application;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.banking.platform.transfer.application.port.out.TransferEventOutboxRepository;
import com.banking.platform.transfer.application.port.out.TransferEventOutboxRepository.OutboxEvent;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

@ExtendWith(MockitoExtension.class)
class TransferFailedEventPublisherTests {
    @Mock
    TransferEventOutboxRepository outbox;

    @Mock
    KafkaTemplate<String, String> kafkaTemplate;

    @Test
    void marksOutboxEventPublishedOnlyAfterBrokerAcknowledgement() {
        OutboxEvent event = new OutboxEvent(
                UUID.randomUUID(), UUID.randomUUID(), "{\"eventType\":\"TransferFailed\"}", 1);
        when(outbox.claimNext(any(), any()))
                .thenReturn(Optional.of(event), Optional.empty());
        when(kafkaTemplate.send("banking.transfer.events.v1",
                event.aggregateId().toString(), event.payload()))
                .thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));

        publisher().publishPendingEvents();

        verify(outbox).markPublished(eq(event.eventId()), any());
    }

    @Test
    void reschedulesFailedPublishWithDurableBackoff() {
        OutboxEvent event = new OutboxEvent(
                UUID.randomUUID(), UUID.randomUUID(), "{\"eventType\":\"TransferFailed\"}", 1);
        CompletableFuture<SendResult<String, String>> failed = new CompletableFuture<>();
        failed.completeExceptionally(new KafkaException("broker unavailable"));
        when(outbox.claimNext(any(), any()))
                .thenReturn(Optional.of(event), Optional.empty());
        when(kafkaTemplate.send("banking.transfer.events.v1",
                event.aggregateId().toString(), event.payload()))
                .thenReturn(failed);

        Instant before = Instant.now();
        publisher().publishPendingEvents();

        verify(outbox).markFailed(eq(event.eventId()), argThat(nextAttempt ->
                !nextAttempt.isBefore(before.plusSeconds(1))
                        && !nextAttempt.isAfter(Instant.now().plusSeconds(2))),
                eq("org.springframework.kafka.KafkaException: broker unavailable"));
    }

    private TransferFailedEventPublisher publisher() {
        return new TransferFailedEventPublisher(
                outbox, kafkaTemplate, "banking.transfer.events.v1", 1000);
    }
}
