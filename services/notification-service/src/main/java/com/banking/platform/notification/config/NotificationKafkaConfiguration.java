package com.banking.platform.notification.config;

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
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

@Configuration
@EnableKafka
@ConditionalOnProperty(name = "notification.kafka.enabled", havingValue = "true",
        matchIfMissing = true)
public class NotificationKafkaConfiguration {
    @Bean
    CommonErrorHandler notificationKafkaErrorHandler(
            KafkaTemplate<Object, Object> kafkaTemplate,
            @Value("${notification.kafka.dead-letter-topic:banking.transfer.events.v1.DLT}")
            String deadLetterTopic,
            @Value("${notification.kafka.retry-attempts:9}") int retryAttempts,
            @Value("${notification.kafka.initial-backoff-ms:1000}") long initialBackoffMs,
            @Value("${notification.kafka.max-backoff-ms:60000}") long maxBackoffMs) {
        var recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
                (record, exception) ->
                        new TopicPartition(deadLetterTopic, record.partition()));
        var backOff = new ExponentialBackOffWithMaxRetries(retryAttempts);
        backOff.setInitialInterval(initialBackoffMs);
        backOff.setMultiplier(2.0);
        backOff.setMaxInterval(maxBackoffMs);
        return new DefaultErrorHandler(recoverer, backOff);
    }
}
