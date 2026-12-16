package com.banking.platform.notification.integration;

import com.banking.platform.notification.application.NotificationService;
import com.banking.platform.notification.domain.TransferFailedEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "notification.kafka.enabled", havingValue = "true",
        matchIfMissing = true)
public class TransferFailedEventListener {
    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;

    public TransferFailedEventListener(
            ObjectMapper objectMapper, NotificationService notificationService) {
        this.objectMapper = objectMapper;
        this.notificationService = notificationService;
    }

    @KafkaListener(topics = "${notification.kafka.topic:banking.transfer.events.v1}")
    public void receive(String payload) {
        TransferFailedEvent event;
        try {
            event = objectMapper.readValue(payload, TransferFailedEvent.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Invalid TransferFailed event payload", exception);
        }
        notificationService.recordTransferFailed(event);
    }
}
