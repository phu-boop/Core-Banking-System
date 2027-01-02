package com.banking.platform.transfer.persistence;

import com.banking.platform.transfer.application.port.out.TransferEventOutboxRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcTransferEventOutboxRepository implements TransferEventOutboxRepository {
    private final JdbcTemplate jdbc;

    public JdbcTransferEventOutboxRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<OutboxEvent> claimNext(Instant now, Instant leaseUntil) {
        return jdbc.query("""
                WITH candidate AS (
                    SELECT event_id
                    FROM transfer_schema.transfer_event_outbox
                    WHERE (status = 'PENDING' AND next_attempt_at <= ?)
                       OR (status = 'IN_FLIGHT' AND lease_until <= ?)
                    ORDER BY next_attempt_at, created_at
                    FOR UPDATE SKIP LOCKED
                    LIMIT 1
                )
                UPDATE transfer_schema.transfer_event_outbox AS outbox
                SET status = 'IN_FLIGHT',
                    attempt_count = outbox.attempt_count + 1,
                    lease_until = ?,
                    updated_at = ?
                FROM candidate
                WHERE outbox.event_id = candidate.event_id
                RETURNING outbox.event_id, outbox.aggregate_id, outbox.payload,
                          outbox.attempt_count
                """, rs -> rs.next()
                        ? Optional.of(new OutboxEvent(
                                rs.getObject("event_id", UUID.class),
                                rs.getObject("aggregate_id", UUID.class),
                                rs.getString("payload"),
                                rs.getInt("attempt_count")))
                        : Optional.empty(),
                Timestamp.from(now), Timestamp.from(now), Timestamp.from(leaseUntil),
                Timestamp.from(now));
    }

    @Override
    public void markPublished(UUID eventId, Instant publishedAt) {
        jdbc.update("""
                UPDATE transfer_schema.transfer_event_outbox
                SET status = 'PUBLISHED', published_at = ?, lease_until = NULL,
                    last_error = NULL, updated_at = ?
                WHERE event_id = ?
                """, Timestamp.from(publishedAt), Timestamp.from(publishedAt), eventId);
    }

    @Override
    public void markFailed(UUID eventId, Instant nextAttemptAt, String error) {
        jdbc.update("""
                UPDATE transfer_schema.transfer_event_outbox
                SET status = 'PENDING', next_attempt_at = ?, lease_until = NULL,
                    last_error = ?, updated_at = ?
                WHERE event_id = ?
                """, Timestamp.from(nextAttemptAt), truncate(error, 1000),
                Timestamp.from(Instant.now()), eventId);
    }

    @Override
    public List<OutboxSummary> list(String status, int offset, int limit) {
        return jdbc.query("""
                SELECT event_id, aggregate_id, event_type, status, attempt_count,
                       last_error, next_attempt_at, created_at, updated_at
                FROM transfer_schema.transfer_event_outbox
                WHERE (? IS NULL OR status = ?)
                ORDER BY created_at DESC
                LIMIT ? OFFSET ?
                """,
                (rs, row) -> new OutboxSummary(
                        rs.getObject("event_id", UUID.class),
                        rs.getObject("aggregate_id", UUID.class),
                        rs.getString("event_type"),
                        rs.getString("status"),
                        rs.getInt("attempt_count"),
                        rs.getString("last_error"),
                        rs.getTimestamp("next_attempt_at") == null ? null : rs.getTimestamp("next_attempt_at").toInstant(),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("updated_at").toInstant()),
                status, status, limit, offset);
    }

    @Override
    public long count(String status) {
        Long total = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM transfer_schema.transfer_event_outbox
                WHERE (? IS NULL OR status = ?)
                """, Long.class, status, status);
        return total == null ? 0 : total;
    }

    @Override
    public int replay(UUID eventId, Instant nextAttemptAt) {
        return jdbc.update("""
                UPDATE transfer_schema.transfer_event_outbox
                SET status = 'PENDING',
                    next_attempt_at = ?,
                    lease_until = NULL,
                    updated_at = ?
                WHERE event_id = ? AND status IN ('PENDING', 'IN_FLIGHT')
                """, Timestamp.from(nextAttemptAt), Timestamp.from(Instant.now()), eventId);
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
