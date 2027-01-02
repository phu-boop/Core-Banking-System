package com.banking.platform.notification.persistence;

import com.banking.platform.notification.application.port.out.NotificationRepository;
import com.banking.platform.notification.application.port.out.NotificationRepository.DeliveryDispatch;
import com.banking.platform.notification.domain.NotificationAttempt;
import com.banking.platform.notification.domain.NotificationInboxItem;
import com.banking.platform.notification.domain.NotificationRecord;
import com.banking.platform.notification.domain.NotificationRequest;
import com.banking.platform.notification.domain.NotificationStatus;
import com.banking.platform.notification.domain.NotificationOutboxItem;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcNotificationRepository implements NotificationRepository {
    private final JdbcTemplate jdbc;
    private final RowMapper<NotificationRecord> notificationMapper = (rs, row) ->
            new NotificationRecord(
                    rs.getObject("notification_id", UUID.class),
                    rs.getString("notification_key"),
                    rs.getString("recipient_ref"),
                    rs.getString("template_code"),
                    rs.getString("channel"),
                    rs.getString("correlation_id"),
                    NotificationStatus.valueOf(rs.getString("status")),
                    rs.getTimestamp("created_at").toInstant(),
                    rs.getTimestamp("updated_at").toInstant());

    private final RowMapper<NotificationAttempt> attemptMapper = (rs, row) ->
            new NotificationAttempt(
                    rs.getObject("attempt_id", UUID.class),
                    rs.getObject("notification_id", UUID.class),
                    rs.getInt("attempt_number"),
                    NotificationStatus.valueOf(rs.getString("status")),
                    rs.getString("provider_reference"),
                    rs.getString("error_code"),
                    rs.getTimestamp("attempted_at").toInstant());

    public JdbcNotificationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<NotificationRecord> findByKey(String notificationKey) {
        return jdbc.query("""
                SELECT * FROM notification_schema.notifications
                WHERE notification_key = ?
                """, notificationMapper, notificationKey).stream().findFirst();
    }

    @Override
    public NotificationRecord insert(NotificationRequest request) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO notification_schema.notifications
                (notification_id, notification_key, recipient_ref, template_code,
                 channel, correlation_id, status)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, request.notificationKey(), request.recipientRef(),
                request.templateCode(), request.channel(), request.correlationId(),
                NotificationStatus.REQUESTED.name());
        return find(id);
    }

    @Override
    public NotificationRecord find(UUID notificationId) {
        return jdbc.query("""
                SELECT * FROM notification_schema.notifications
                WHERE notification_id = ?
                """, notificationMapper, notificationId).stream()
                .findFirst()
                .orElseThrow(() -> new NotificationNotFoundException(notificationId));
    }

    @Override
    @Transactional
    public void enqueueDelivery(UUID notificationId) {
        NotificationRecord notification = find(notificationId);
        if (notification.status() != NotificationStatus.REQUESTED) {
            return;
        }
        jdbc.update("""
                INSERT INTO notification_schema.notification_delivery_outbox
                    (notification_id, status)
                VALUES (?, 'PENDING')
                ON CONFLICT (notification_id) DO NOTHING
                """, notificationId);
    }

    @Override
    @Transactional
    public Optional<DeliveryDispatch> claimNextDelivery(
            UUID claimToken, Instant now, Instant leaseExpiresAt) {
        var candidates = jdbc.query("""
                SELECT n.*
                FROM notification_schema.notification_delivery_outbox o
                JOIN notification_schema.notifications n
                    ON n.notification_id = o.notification_id
                WHERE o.status = 'PENDING'
                ORDER BY o.created_at
                LIMIT 1
                FOR UPDATE OF o SKIP LOCKED
                """, (rs, row) -> new DeliveryDispatch(
                notificationMapper.mapRow(rs, row), claimToken));
        if (candidates.isEmpty()) {
            return Optional.empty();
        }

        DeliveryDispatch candidate = candidates.get(0);
        int claimed = jdbc.update("""
                UPDATE notification_schema.notification_delivery_outbox
                SET status = 'IN_PROGRESS', claim_token = ?, lease_expires_at = ?,
                    updated_at = ?
                WHERE notification_id = ? AND status = 'PENDING'
                """, claimToken, Timestamp.from(leaseExpiresAt), Timestamp.from(now),
                candidate.notification().notificationId());
        return claimed == 1 ? Optional.of(candidate) : Optional.empty();
    }

    @Override
    @Transactional
    public int markExpiredDeliveriesForReconciliation(Instant now) {
        var expired = jdbc.query("""
                SELECT n.*, o.claim_token
                FROM notification_schema.notification_delivery_outbox o
                JOIN notification_schema.notifications n
                    ON n.notification_id = o.notification_id
                WHERE o.status = 'IN_PROGRESS' AND o.lease_expires_at <= ?
                FOR UPDATE OF o SKIP LOCKED
                """, (rs, row) -> new DeliveryDispatch(
                notificationMapper.mapRow(rs, row),
                rs.getObject("claim_token", UUID.class)), Timestamp.from(now));

        int heldCount = 0;
        for (DeliveryDispatch dispatch : expired) {
            UUID notificationId = dispatch.notification().notificationId();
            int held = jdbc.update("""
                    UPDATE notification_schema.notification_delivery_outbox
                    SET status = 'RECONCILIATION_REQUIRED', lease_expires_at = NULL,
                        updated_at = ?
                    WHERE notification_id = ? AND status = 'IN_PROGRESS'
                        AND claim_token = ?
                    """, Timestamp.from(now), notificationId, dispatch.claimToken());
            if (held == 0) {
                continue;
            }
            updateStatus(notificationId, NotificationStatus.UNRESOLVED);
            insertOrUpdateDispatchAttempt(dispatch, NotificationStatus.UNRESOLVED,
                    null, "DELIVERY_OUTCOME_UNKNOWN");
            heldCount++;
        }
        return heldCount;
    }

    @Override
    @Transactional
    public boolean recordDeliveryResult(DeliveryDispatch dispatch, NotificationStatus status,
                                        String providerReference, String errorCode) {
        UUID notificationId = dispatch.notification().notificationId();
        String outboxStatus = status == NotificationStatus.UNRESOLVED
                ? "RECONCILIATION_REQUIRED" : "COMPLETED";
        int updated = jdbc.update("""
                UPDATE notification_schema.notification_delivery_outbox
                SET status = ?, claim_token = CASE WHEN ? = 'COMPLETED'
                        THEN NULL ELSE claim_token END,
                    lease_expires_at = NULL, updated_at = ?
                WHERE notification_id = ? AND claim_token = ?
                    AND status IN ('IN_PROGRESS', 'RECONCILIATION_REQUIRED')
                """, outboxStatus, outboxStatus, Timestamp.from(Instant.now()),
                notificationId, dispatch.claimToken());
        if (updated == 0) {
            return false;
        }

        updateStatus(notificationId, status);
        insertOrUpdateDispatchAttempt(dispatch, status, providerReference, errorCode);
        return true;
    }

    private void insertOrUpdateDispatchAttempt(DeliveryDispatch dispatch,
                                               NotificationStatus status,
                                               String providerReference, String errorCode) {
        UUID notificationId = dispatch.notification().notificationId();
        int updated = jdbc.update("""
                UPDATE notification_schema.notification_attempts
                SET status = ?, provider_reference = ?, error_code = ?,
                    attempted_at = ?
                WHERE notification_id = ? AND dispatch_claim_token = ?
                """, status.name(), providerReference, errorCode,
                Timestamp.from(Instant.now()), notificationId, dispatch.claimToken());
        if (updated > 0) {
            return;
        }
        int attemptNumber = jdbc.queryForObject("""
                SELECT COALESCE(MAX(attempt_number), 0) + 1
                FROM notification_schema.notification_attempts
                WHERE notification_id = ?
                """, Integer.class, notificationId);
        UUID attemptId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO notification_schema.notification_attempts
                    (attempt_id, notification_id, attempt_number, status,
                     provider_reference, error_code, dispatch_claim_token)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, attemptId, notificationId, attemptNumber, status.name(),
                providerReference, errorCode, dispatch.claimToken());
    }

    @Override
    public NotificationRecord updateStatus(UUID notificationId, NotificationStatus status) {
        jdbc.update("""
                UPDATE notification_schema.notifications
                SET status = ?, updated_at = ?
                WHERE notification_id = ?
                """, status.name(), Timestamp.from(Instant.now()), notificationId);
        return find(notificationId);
    }

    @Override
    public NotificationAttempt insertAttempt(UUID notificationId, int attemptNumber,
                                             NotificationStatus status,
                                             String providerReference, String errorCode) {
        UUID attemptId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO notification_schema.notification_attempts
                (attempt_id, notification_id, attempt_number, status,
                 provider_reference, error_code, dispatch_claim_token)
                VALUES (?, ?, ?, ?, ?, ?, NULL)
                """, attemptId, notificationId, attemptNumber, status.name(),
                providerReference, errorCode);
        return new NotificationAttempt(attemptId, notificationId, attemptNumber,
                status, providerReference, errorCode, Instant.now());
    }

    @Override
    public List<NotificationAttempt> findAttempts(UUID notificationId) {
        return jdbc.query("""
                SELECT * FROM notification_schema.notification_attempts
                WHERE notification_id = ?
                ORDER BY attempt_number
                """, attemptMapper, notificationId);
    }

    @Override
    @Transactional
    public boolean recordTransferFailure(UUID eventId, String consumerName, String eventType,
                                         NotificationRequest request, UUID transferId,
                                         String failureCode, Instant occurredAt) {
        int claimed = jdbc.update("""
                INSERT INTO notification_schema.processed_events
                    (event_id, consumer_name, event_type)
                VALUES (?, ?, ?)
                ON CONFLICT (event_id, consumer_name) DO NOTHING
                """, eventId.toString(), consumerName, eventType);
        if (claimed == 0) {
            return false;
        }

        jdbc.update("""
                INSERT INTO notification_schema.notifications
                    (notification_id, notification_key, recipient_ref, template_code,
                     channel, correlation_id, status, resource_type, resource_id,
                     failure_code, created_at, updated_at)
                VALUES (?, ?, ?, ?, 'IN_APP', ?, 'DELIVERED', 'TRANSFER', ?, ?, ?, ?)
                ON CONFLICT (notification_key) DO NOTHING
                """, UUID.randomUUID(), "transfer-failed:" + transferId,
                request.recipientRef(), request.templateCode(), request.correlationId(),
                transferId, failureCode, Timestamp.from(occurredAt), Timestamp.from(occurredAt));
        return true;
    }

    @Override
    @Transactional
    public boolean recordTransferSettled(UUID eventId, String consumerName, String eventType,
                                         NotificationRequest request, UUID transferId,
                                         Instant occurredAt) {
        int claimed = jdbc.update("""
                INSERT INTO notification_schema.processed_events
                    (event_id, consumer_name, event_type)
                VALUES (?, ?, ?)
                ON CONFLICT (event_id, consumer_name) DO NOTHING
                """, eventId.toString(), consumerName, eventType);
        if (claimed == 0) {
            return false;
        }

        jdbc.update("""
                INSERT INTO notification_schema.notifications
                    (notification_id, notification_key, recipient_ref, template_code,
                     channel, correlation_id, status, resource_type, resource_id,
                     failure_code, created_at, updated_at)
                VALUES (?, ?, ?, ?, 'IN_APP', ?, 'DELIVERED', 'TRANSFER', ?, 'NONE', ?, ?)
                ON CONFLICT (notification_key) DO NOTHING
                """, UUID.randomUUID(), request.notificationKey(),
                request.recipientRef(), request.templateCode(), request.correlationId(),
                transferId, Timestamp.from(occurredAt), Timestamp.from(occurredAt));
        return true;
    }

    @Override
    @Transactional
    public boolean recordP2pReceived(com.banking.platform.notification.domain.P2pReceivedEvent event) {
        int claimed = jdbc.update("""
                INSERT INTO notification_schema.processed_events
                    (event_id, consumer_name, event_type)
                VALUES (?, 'p2p-received-inbox-v1', ?)
                ON CONFLICT (event_id, consumer_name) DO NOTHING
                """, event.eventId().toString(), event.eventType());
        if (claimed == 0) {
            return false;
        }
        jdbc.update("""
                INSERT INTO notification_schema.notifications
                    (notification_id, notification_key, recipient_ref, template_code,
                     channel, correlation_id, status, resource_type, resource_id,
                     failure_code, created_at, updated_at)
                VALUES (?, ?, ?, 'P2P_RECEIVED', 'IN_APP', ?, 'DELIVERED',
                        'TRANSFER', ?, 'NONE', ?, ?)
                ON CONFLICT (notification_key) DO NOTHING
                """, UUID.randomUUID(), "p2p-received:" + event.transferId(),
                event.recipientUserId().toString(), event.correlationId(),
                event.transferId(), Timestamp.from(event.occurredAt()),
                Timestamp.from(event.occurredAt()));
        return true;
    }

    @Override
    public List<NotificationRecord> list(String status, String channel, String templateCode,
                                         int offset, int limit) {
        return jdbc.query("""
                SELECT notification_id, notification_key, recipient_ref, template_code,
                       channel, correlation_id, status, created_at, updated_at
                FROM notification_schema.notifications
                WHERE (? IS NULL OR status = ?)
                  AND (? IS NULL OR channel = ?)
                  AND (? IS NULL OR template_code ILIKE '%' || ? || '%')
                ORDER BY created_at DESC, notification_id DESC
                LIMIT ? OFFSET ?
                """, notificationMapper,
                status, status, channel, channel, templateCode, templateCode, limit, offset);
    }

    @Override
    public long count(String status, String channel, String templateCode) {
        Long total = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM notification_schema.notifications
                WHERE (? IS NULL OR status = ?)
                  AND (? IS NULL OR channel = ?)
                  AND (? IS NULL OR template_code ILIKE '%' || ? || '%')
                """, Long.class,
                status, status, channel, channel, templateCode, templateCode);
        return total == null ? 0 : total;
    }

    @Override
    public List<NotificationOutboxItem> listOutbox(String status, int offset, int limit) {
        return jdbc.query("""
                SELECT n.notification_id, n.notification_key, n.recipient_ref,
                       n.template_code, n.channel, o.status,
                       n.created_at, n.updated_at, o.lease_expires_at,
                       COALESCE(
                           (SELECT a.error_code
                            FROM notification_schema.notification_attempts a
                            WHERE a.notification_id = n.notification_id
                            ORDER BY a.attempt_number DESC
                            LIMIT 1),
                           NULL
                       ) AS error_code
                FROM notification_schema.notification_delivery_outbox o
                JOIN notification_schema.notifications n
                  ON n.notification_id = o.notification_id
                WHERE (? IS NULL OR o.status = ?)
                ORDER BY o.created_at DESC
                LIMIT ? OFFSET ?
                """,
                (rs, row) -> new NotificationOutboxItem(
                        rs.getObject("notification_id", UUID.class),
                        rs.getString("notification_key"),
                        rs.getString("recipient_ref"),
                        rs.getString("template_code"),
                        rs.getString("channel"),
                        rs.getString("status"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("updated_at").toInstant(),
                        rs.getTimestamp("lease_expires_at") == null
                                ? null : rs.getTimestamp("lease_expires_at").toInstant(),
                        rs.getString("error_code")),
                status, status, limit, offset);
    }

    @Override
    public long countOutbox(String status) {
        Long total = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM notification_schema.notification_delivery_outbox o
                WHERE (? IS NULL OR o.status = ?)
                """, Long.class, status, status);
        return total == null ? 0 : total;
    }

    @Override
    public int replayOutbox(UUID notificationId, Instant now) {
        int updated = jdbc.update("""
                UPDATE notification_schema.notification_delivery_outbox
                SET status = 'PENDING',
                    claim_token = NULL,
                    lease_expires_at = NULL,
                    updated_at = ?
                WHERE notification_id = ? AND status IN ('RECONCILIATION_REQUIRED', 'IN_PROGRESS')
                """, Timestamp.from(now), notificationId);
        if (updated == 1) {
            jdbc.update("""
                    UPDATE notification_schema.notifications
                    SET status = 'REQUESTED', updated_at = ?
                    WHERE notification_id = ?
                    """, Timestamp.from(now), notificationId);
        }
        return updated;
    }

    @Override
    public List<NotificationInboxItem> findInbox(String recipientRef, int limit) {
        return jdbc.query("""
                SELECT notification_id, template_code, resource_type, resource_id,
                       failure_code, correlation_id, created_at, read_at
                FROM notification_schema.notifications
                WHERE recipient_ref = ? AND channel = 'IN_APP'
                ORDER BY created_at DESC, notification_id DESC
                LIMIT ?
                """, (rs, row) -> new NotificationInboxItem(
                rs.getObject("notification_id", UUID.class),
                rs.getString("template_code"),
                rs.getString("resource_type"),
                rs.getObject("resource_id", UUID.class),
                rs.getString("failure_code"),
                rs.getString("correlation_id"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("read_at") == null
                        ? null : rs.getTimestamp("read_at").toInstant()),
                recipientRef, limit);
    }

    @Override
    public Optional<NotificationInboxItem> markRead(UUID notificationId,
                                                   String recipientRef, Instant readAt) {
        int updated = jdbc.update("""
                UPDATE notification_schema.notifications
                SET read_at = COALESCE(read_at, ?), updated_at = ?
                WHERE notification_id = ? AND recipient_ref = ? AND channel = 'IN_APP'
                """, Timestamp.from(readAt), Timestamp.from(readAt), notificationId, recipientRef);
        if (updated == 0) {
            return Optional.empty();
        }
        return jdbc.query("""
                SELECT notification_id, template_code, resource_type, resource_id,
                       failure_code, correlation_id, created_at, read_at
                FROM notification_schema.notifications
                WHERE notification_id = ? AND recipient_ref = ? AND channel = 'IN_APP'
                """, (rs, row) -> new NotificationInboxItem(
                rs.getObject("notification_id", UUID.class),
                rs.getString("template_code"),
                rs.getString("resource_type"),
                rs.getObject("resource_id", UUID.class),
                rs.getString("failure_code"),
                rs.getString("correlation_id"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("read_at").toInstant()),
                notificationId, recipientRef).stream().findFirst();
    }

    public static class NotificationNotFoundException extends RuntimeException {
        public NotificationNotFoundException(UUID id) {
            super("Notification not found: " + id);
        }
    }
}
