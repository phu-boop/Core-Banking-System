package com.banking.platform.transfer.persistence;

import com.banking.platform.transfer.application.port.out.ScheduledTransferRepository;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcScheduledTransferRepository implements ScheduledTransferRepository {
    private static final String SELECT_COLUMNS = """
            schedule_id, owner_subject, source_account_id, destination_account_id,
            processing_branch_id, amount, currency, frequency, next_run_date,
            note, status, last_executed_at, last_transfer_id, last_error,
            attempt_count, created_at, updated_at
            """;

    private final JdbcTemplate jdbc;

    public JdbcScheduledTransferRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<ScheduledTransferItem> findByOwner(String ownerSubject) {
        return jdbc.query(
                "SELECT " + SELECT_COLUMNS
                        + " FROM transfer_schema.scheduled_transfer"
                        + " WHERE owner_subject = ?"
                        + " ORDER BY next_run_date ASC, created_at DESC",
                (rs, rowNum) -> mapRow(rs),
                ownerSubject);
    }

    @Override
    public Optional<ScheduledTransferItem> findByIdAndOwner(UUID scheduleId, String ownerSubject) {
        return jdbc.query(
                "SELECT " + SELECT_COLUMNS
                        + " FROM transfer_schema.scheduled_transfer"
                        + " WHERE schedule_id = ? AND owner_subject = ?",
                (rs, rowNum) -> mapRow(rs),
                scheduleId,
                ownerSubject).stream().findFirst();
    }

    @Override
    public void insert(ScheduledTransferItem item) {
        jdbc.update("""
                INSERT INTO transfer_schema.scheduled_transfer (
                    schedule_id, owner_subject, source_account_id, destination_account_id,
                    processing_branch_id, amount, currency, frequency, next_run_date,
                    note, status, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                item.scheduleId(),
                item.ownerSubject(),
                item.sourceAccountId(),
                item.destinationAccountId(),
                item.processingBranchId(),
                item.amount(),
                item.currency(),
                item.frequency(),
                Date.valueOf(item.nextRunDate()),
                item.note(),
                item.status(),
                Timestamp.from(item.createdAt()),
                Timestamp.from(item.updatedAt()));
    }

    @Override
    public int updateStatus(UUID scheduleId, String ownerSubject, String status, Instant updatedAt) {
        return jdbc.update("""
                UPDATE transfer_schema.scheduled_transfer
                SET status = ?,
                    locked_until = NULL,
                    updated_at = ?
                WHERE schedule_id = ? AND owner_subject = ?
                """, status, Timestamp.from(updatedAt), scheduleId, ownerSubject);
    }

    @Override
    public int updateSchedule(
            UUID scheduleId,
            String ownerSubject,
            UUID destinationAccountId,
            BigDecimal amount,
            String frequency,
            LocalDate nextRunDate,
            String note,
            Instant updatedAt) {
        return jdbc.update("""
                UPDATE transfer_schema.scheduled_transfer
                SET destination_account_id = ?,
                    amount = ?,
                    frequency = ?,
                    next_run_date = ?,
                    note = ?,
                    locked_until = NULL,
                    updated_at = ?
                WHERE schedule_id = ? AND owner_subject = ?
                """,
                destinationAccountId,
                amount,
                frequency,
                Date.valueOf(nextRunDate),
                note,
                Timestamp.from(updatedAt),
                scheduleId,
                ownerSubject);
    }

    @Override
    public int deleteSchedule(UUID scheduleId, String ownerSubject) {
        return jdbc.update("""
                DELETE FROM transfer_schema.scheduled_transfer
                WHERE schedule_id = ? AND owner_subject = ?
                """, scheduleId, ownerSubject);
    }

    @Override
    public Optional<ScheduledTransferItem> claimNextDue(LocalDate today, Instant now, Instant leaseUntil) {
        return jdbc.query("""
                WITH candidate AS (
                    SELECT schedule_id
                    FROM transfer_schema.scheduled_transfer
                    WHERE status = 'ACTIVE'
                      AND next_run_date <= ?
                      AND (locked_until IS NULL OR locked_until <= ?)
                    ORDER BY next_run_date ASC, created_at ASC
                    FOR UPDATE SKIP LOCKED
                    LIMIT 1
                )
                UPDATE transfer_schema.scheduled_transfer AS st
                SET locked_until = ?,
                    attempt_count = st.attempt_count + 1,
                    updated_at = ?
                FROM candidate
                WHERE st.schedule_id = candidate.schedule_id
                RETURNING st.schedule_id, st.owner_subject, st.source_account_id,
                          st.destination_account_id, st.processing_branch_id,
                          st.amount, st.currency, st.frequency, st.next_run_date,
                          st.note, st.status, st.last_executed_at, st.last_transfer_id,
                          st.last_error, st.attempt_count, st.created_at, st.updated_at
                """,
                rs -> rs.next() ? Optional.of(mapRow(rs)) : Optional.empty(),
                Date.valueOf(today),
                Timestamp.from(now),
                Timestamp.from(leaseUntil),
                Timestamp.from(now));
    }

    @Override
    public void markExecutionSucceeded(
            UUID scheduleId,
            String nextStatus,
            LocalDate nextRunDate,
            UUID transferId,
            Instant executedAt) {
        jdbc.update("""
                UPDATE transfer_schema.scheduled_transfer
                SET status = ?,
                    next_run_date = ?,
                    last_executed_at = ?,
                    last_transfer_id = ?,
                    last_error = NULL,
                    locked_until = NULL,
                    attempt_count = 0,
                    updated_at = ?
                WHERE schedule_id = ?
                """,
                nextStatus,
                Date.valueOf(nextRunDate),
                Timestamp.from(executedAt),
                transferId,
                Timestamp.from(executedAt),
                scheduleId);
    }

    @Override
    public void markExecutionFailed(
            UUID scheduleId,
            UUID transferId,
            String error,
            Instant retryAfter,
            Instant updatedAt) {
        jdbc.update("""
                UPDATE transfer_schema.scheduled_transfer
                SET last_transfer_id = COALESCE(?, last_transfer_id),
                    last_error = ?,
                    locked_until = ?,
                    updated_at = ?
                WHERE schedule_id = ?
                """,
                transferId,
                truncate(error, 255),
                Timestamp.from(retryAfter),
                Timestamp.from(updatedAt),
                scheduleId);
    }

    private ScheduledTransferItem mapRow(ResultSet rs) throws SQLException {
        Timestamp lastExecuted = rs.getTimestamp("last_executed_at");
        return new ScheduledTransferItem(
                rs.getObject("schedule_id", UUID.class),
                rs.getString("owner_subject"),
                rs.getObject("source_account_id", UUID.class),
                rs.getObject("destination_account_id", UUID.class),
                rs.getObject("processing_branch_id", UUID.class),
                rs.getBigDecimal("amount"),
                rs.getString("currency"),
                rs.getString("frequency"),
                rs.getDate("next_run_date").toLocalDate(),
                rs.getString("note"),
                rs.getString("status"),
                lastExecuted == null ? null : lastExecuted.toInstant(),
                rs.getObject("last_transfer_id", UUID.class),
                rs.getString("last_error"),
                rs.getInt("attempt_count"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
