package com.banking.platform.notification.config;

import com.fasterxml.jackson.core.JsonProcessingException;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.RetryListener;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

@Configuration
@EnableKafka
@ConditionalOnProperty(name = "notification.kafka.enabled", havingValue = "true",
        matchIfMissing = true)
public class NotificationKafkaConfiguration {

    /**
     * Single error handler for all Kafka consumers. Routes dead letters per topic:
     * DLT topic = original topic name + ".DLT".
     */
    @Bean
    CommonErrorHandler notificationKafkaErrorHandler(
            KafkaTemplate<Object, Object> kafkaTemplate,
            MeterRegistry meterRegistry,
            @Value("${notification.kafka.retry-attempts:9}") int retryAttempts,
            @Value("${notification.kafka.initial-backoff-ms:1000}") long initialBackoffMs,
            @Value("${notification.kafka.max-backoff-ms:60000}") long maxBackoffMs) {
        return buildErrorHandler(kafkaTemplate, meterRegistry,
                retryAttempts, initialBackoffMs, maxBackoffMs);
    }

    private static CommonErrorHandler buildErrorHandler(
            KafkaTemplate<Object, Object> kafkaTemplate,
            MeterRegistry meterRegistry,
            int retryAttempts,
            long initialBackoffMs,
            long maxBackoffMs) {
        var recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
                (record, exception) ->
                        new TopicPartition(record.topic() + ".DLT", record.partition()));
        var backOff = new ExponentialBackOffWithMaxRetries(retryAttempts);
        backOff.setInitialInterval(initialBackoffMs);
        backOff.setMultiplier(2.0);
        backOff.setMaxInterval(maxBackoffMs);
        var handler = new DefaultErrorHandler(recoverer, backOff);
        handler.addNotRetryableExceptions(
                IllegalArgumentException.class, JsonProcessingException.class);
        handler.setRetryListeners(new RetryListener() {
            @Override
            public void failedDelivery(ConsumerRecord<?, ?> record, Exception ex,
                                       int deliveryAttempt) {
                meterRegistry.counter("notification.kafka.retry",
                        "topic", record.topic(),
                        "attempt", String.valueOf(deliveryAttempt)).increment();
            }

            @Override
            public void recoveryFailed(ConsumerRecord<?, ?> record, Exception ex,
                                       Exception recoveryException) {
                meterRegistry.counter("notification.kafka.dlt_total",
                        "topic", record.topic()).increment();
            }
        });
        return handler;
    }
}
