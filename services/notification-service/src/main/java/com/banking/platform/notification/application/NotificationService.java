package com.banking.platform.notification.application;

import com.banking.platform.notification.domain.NotificationAttempt;
import com.banking.platform.notification.domain.NotificationInboxItem;
import com.banking.platform.notification.domain.NotificationRecord;
import com.banking.platform.notification.domain.NotificationRequest;
import com.banking.platform.notification.domain.TransferFailedEvent;
import com.banking.platform.notification.domain.TransferSettledEvent;
import com.banking.platform.notification.application.port.out.NotificationRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {
    private final NotificationRepository repository;

    public NotificationService(NotificationRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public NotificationRecord request(NotificationRequest request) {
        validate(request);
        return repository.findByKey(request.notificationKey())
                .orElseGet(() -> repository.insert(request));
    }

    @Transactional
    public NotificationRecord deliver(UUID notificationId) {
        repository.enqueueDelivery(notificationId);
        return repository.find(notificationId);
    }

    @Transactional(readOnly = true)
    public NotificationRecord get(UUID notificationId) {
        return repository.find(notificationId);
    }

    @Transactional(readOnly = true)
    public List<NotificationAttempt> attempts(UUID notificationId) {
        return repository.findAttempts(notificationId);
    }

    @Transactional
    public boolean recordTransferFailed(TransferFailedEvent event) {
        validate(event);
        NotificationRequest request = new NotificationRequest(
                "transfer-failed:" + event.transferId(),
                event.recipientUserId().toString(),
                "TRANSFER_FAILED",
                "IN_APP",
                event.correlationId());
        return repository.recordTransferFailure(event.eventId(), "transfer-failed-inbox-v1",
                event.eventType(), request, event.transferId(), event.failureCode(),
                event.occurredAt());
    }

    @Transactional
    public boolean recordTransferSettled(TransferSettledEvent event) {
        validate(event);
        NotificationRequest request = new NotificationRequest(
                "transfer-settled:" + event.transferId(),
                event.recipientUserId().toString(),
                "TRANSFER_SETTLED",
                "IN_APP",
                event.correlationId());
        return repository.recordTransferSettled(event.eventId(), "transfer-settled-inbox-v1",
                event.eventType(), request, event.transferId(), event.occurredAt());
    }

    @Transactional
    public boolean recordP2pReceived(com.banking.platform.notification.domain.P2pReceivedEvent event) {
        if (event == null || event.eventId() == null
                || !"P2PReceived".equals(event.eventType())
                || event.schemaVersion() != 1
                || event.occurredAt() == null
                || event.transferId() == null
                || event.transactionId() == null
                || event.recipientUserId() == null
                || event.sourceAccountId() == null
                || event.destinationAccountId() == null
                || event.amount() == null
                || event.amount().compareTo(java.math.BigDecimal.ZERO) <= 0
                || event.correlationId() == null || event.correlationId().isBlank()) {
            throw new IllegalArgumentException("Invalid P2PReceived event");
        }
        NotificationRequest request = new NotificationRequest(
                "p2p-received:" + event.transferId(),
                event.recipientUserId().toString(),
                "P2P_RECEIVED",
                "IN_APP",
                event.correlationId());
        return repository.recordP2pReceived(event);
    }

    @Transactional(readOnly = true)
    public List<NotificationInboxItem> inbox(String recipientRef, int limit) {
        if (recipientRef == null || recipientRef.isBlank()) {
            throw new IllegalArgumentException("Notification recipient is required");
        }
        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException("Notification limit must be between 1 and 100");
        }
        return repository.findInbox(recipientRef, limit);
    }

    @Transactional
    public Optional<NotificationInboxItem> markRead(UUID notificationId, String recipientRef) {
        if (recipientRef == null || recipientRef.isBlank()) {
            throw new IllegalArgumentException("Notification recipient is required");
        }
        return repository.markRead(notificationId, recipientRef, Instant.now());
    }

    @Transactional(readOnly = true)
    public com.banking.platform.notification.domain.NotificationListResponse list(
            String status, String channel, String templateCode, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("page and size are invalid");
        }
        String normalizedStatus = normalizeFilter(status);
        String normalizedChannel = normalizeFilter(channel);
        String normalizedTemplate = normalizeFilter(templateCode);
        int offset = page * size;
        return new com.banking.platform.notification.domain.NotificationListResponse(
                repository.list(normalizedStatus, normalizedChannel, normalizedTemplate, offset, size),
                page,
                size,
                repository.count(normalizedStatus, normalizedChannel, normalizedTemplate));
    }

    @Transactional(readOnly = true)
    public NotificationOutboxPage listOutbox(String status, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("page and size are invalid");
        }
        String normalizedStatus = normalizeFilter(status);
        int offset = page * size;
        return new NotificationOutboxPage(
                repository.listOutbox(normalizedStatus, offset, size),
                page,
                size,
                repository.countOutbox(normalizedStatus));
    }

    @Transactional
    public boolean replayOutbox(UUID notificationId) {
        if (notificationId == null) {
            throw new IllegalArgumentException("notificationId is required");
        }
        return repository.replayOutbox(notificationId, Instant.now()) == 1;
    }

    public record NotificationOutboxPage(
            List<com.banking.platform.notification.domain.NotificationOutboxItem> items,
            int page,
            int size,
            long total) {}

    private String normalizeFilter(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private void validate(TransferFailedEvent event) {
        if (event == null || event.eventId() == null
                || !"TransferFailed".equals(event.eventType())
                || event.schemaVersion() != 1
                || event.occurredAt() == null
                || event.transferId() == null
                || event.transactionId() == null
                || event.recipientUserId() == null
                || !"INSUFFICIENT_FUNDS".equals(event.failureCode())
                || event.correlationId() == null || event.correlationId().isBlank()) {
            throw new IllegalArgumentException("Invalid TransferFailed event");
        }
    }

    private void validate(TransferSettledEvent event) {
        if (event == null || event.eventId() == null
                || !"TransferSettled".equals(event.eventType())
                || event.schemaVersion() != 1
                || event.occurredAt() == null
                || event.transferId() == null
                || event.transactionId() == null
                || event.recipientUserId() == null
                || event.correlationId() == null || event.correlationId().isBlank()) {
            throw new IllegalArgumentException("Invalid TransferSettled event");
        }
    }

    private void validate(NotificationRequest request) {
        if (request == null
                || request.notificationKey() == null || request.notificationKey().isBlank()
                || request.recipientRef() == null || request.recipientRef().isBlank()
                || request.templateCode() == null || request.templateCode().isBlank()
                || request.channel() == null || request.channel().isBlank()
                || request.correlationId() == null || request.correlationId().isBlank()) {
            throw new IllegalArgumentException("Notification request fields are required");
        }
    }
}
