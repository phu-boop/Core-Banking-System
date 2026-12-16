package com.banking.platform.transfer.application;

import com.banking.platform.transfer.application.port.out.TransferEventOutboxRepository;
import com.banking.platform.transfer.application.port.out.TransferEventOutboxRepository.OutboxEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "transfer.events.outbox.enabled", havingValue = "true",
        matchIfMissing = true)
public class TransferFailedEventPublisher {
    private static final Logger LOGGER =
            LoggerFactory.getLogger(TransferFailedEventPublisher.class);
    private static final int MAX_BATCH_SIZE = 50;
    private static final Duration LEASE_DURATION = Duration.ofMinutes(2);
    private static final Duration MAX_RETRY_DELAY = Duration.ofMinutes(1);

    private final TransferEventOutboxRepository outbox;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final String topic;
    private final long sendTimeoutMillis;

    public TransferFailedEventPublisher(
            TransferEventOutboxRepository outbox,
            KafkaTemplate<String, String> kafkaTemplate,
            @Value("${transfer.events.topic:banking.transfer.events.v1}") String topic,
            @Value("${transfer.events.outbox.send-timeout-ms:10000}") long sendTimeoutMillis) {
        this.outbox = outbox;
        this.kafkaTemplate = kafkaTemplate;
        this.topic = topic;
        this.sendTimeoutMillis = sendTimeoutMillis;
    }

    @Scheduled(fixedDelayString = "${transfer.events.outbox.poll-delay-ms:1000}")
    public void publishPendingEvents() {
        for (int i = 0; i < MAX_BATCH_SIZE; i++) {
            Instant now = Instant.now();
            var claimed = outbox.claimNext(now, now.plus(LEASE_DURATION));
            if (claimed.isEmpty()) {
                return;
            }
            publish(claimed.get());
        }
    }

    private void publish(OutboxEvent event) {
        try {
            kafkaTemplate.send(topic, event.aggregateId().toString(), event.payload())
                    .get(sendTimeoutMillis, TimeUnit.MILLISECONDS);
            outbox.markPublished(event.eventId(), Instant.now());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            reschedule(event, exception);
        } catch (ExecutionException | TimeoutException | KafkaException exception) {
            reschedule(event, exception);
        }
    }

    private void reschedule(OutboxEvent event, Exception exception) {
        long backoffSeconds = Math.min(1L << Math.min(event.attemptCount() - 1, 6),
                MAX_RETRY_DELAY.toSeconds());
        Instant nextAttempt = Instant.now().plusSeconds(backoffSeconds);
        outbox.markFailed(event.eventId(), nextAttempt, exception.getMessage());
        LOGGER.warn("Transfer failure event publish failed; eventId={}, attempt={}, retryAt={}",
                event.eventId(), event.attemptCount(), nextAttempt, exception);
    }
}
