package com.banking.platform.notification.integration;

import com.banking.platform.notification.application.NotificationService;
import com.banking.platform.notification.domain.P2pReceivedEvent;
import com.banking.platform.notification.domain.TransferFailedEvent;
import com.banking.platform.notification.domain.TransferSettledEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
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
        JsonNode root;
        try {
            root = objectMapper.readTree(payload);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Invalid transfer event payload", exception);
        }
        String eventType = root == null ? "" : root.path("eventType").asText("");
        try {
            if ("P2PReceived".equals(eventType)) {
                P2pReceivedEvent received = objectMapper.treeToValue(root, P2pReceivedEvent.class);
                notificationService.recordP2pReceived(received);
                return;
            }
            if ("TransferSettled".equals(eventType)) {
                TransferSettledEvent settled = objectMapper.treeToValue(root, TransferSettledEvent.class);
                notificationService.recordTransferSettled(settled);
                return;
            }
            TransferFailedEvent event = objectMapper.treeToValue(root, TransferFailedEvent.class);
            notificationService.recordTransferFailed(event);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Invalid transfer event payload", exception);
        }
    }
}
