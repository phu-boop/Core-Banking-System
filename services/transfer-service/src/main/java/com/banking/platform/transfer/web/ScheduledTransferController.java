package com.banking.platform.transfer.web;

import com.banking.platform.transfer.application.ChannelAuthorizationService;
import com.banking.platform.transfer.application.TransferExceptions;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/scheduled-transfers")
public class ScheduledTransferController {
    private static final Set<String> FREQUENCIES = Set.of("ONCE", "DAILY", "WEEKLY", "MONTHLY");
    private static final Set<String> MUTABLE_STATUSES = Set.of("ACTIVE", "PAUSED", "CANCELLED");

    private final JdbcTemplate jdbc;
    private final ChannelAuthorizationService channelAuthorization;

    public ScheduledTransferController(
            JdbcTemplate jdbc,
            ChannelAuthorizationService channelAuthorization) {
        this.jdbc = jdbc;
        this.channelAuthorization = channelAuthorization;
    }

    @GetMapping
    public List<ScheduledTransferResponse> list(@AuthenticationPrincipal Jwt jwt) {
        channelAuthorization.requireActivePrincipal(jwt);
        return jdbc.query("""
                SELECT schedule_id, source_account_id, destination_account_id, amount,
                       currency, frequency, next_run_date, note, status, created_at, updated_at
                FROM transfer_schema.scheduled_transfer
                WHERE owner_subject = ?
                ORDER BY next_run_date ASC, created_at DESC
                """, (rs, rowNum) -> new ScheduledTransferResponse(
                rs.getObject("schedule_id", UUID.class),
                rs.getObject("source_account_id", UUID.class),
                rs.getObject("destination_account_id", UUID.class),
                rs.getBigDecimal("amount"),
                rs.getString("currency"),
                rs.getString("frequency"),
                rs.getDate("next_run_date").toLocalDate(),
                rs.getString("note"),
                rs.getString("status"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant()), jwt.getSubject());
    }

    @PostMapping
    public ResponseEntity<ScheduledTransferResponse> create(
            @RequestBody CreateScheduleRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        channelAuthorization.requireActivePrincipal(jwt);
        if (request == null || request.sourceAccountId() == null || request.destinationAccountId() == null) {
            throw new TransferExceptions.ValidationException("sourceAccountId and destinationAccountId are required");
        }
        if (request.sourceAccountId().equals(request.destinationAccountId())) {
            throw new TransferExceptions.ValidationException("source and destination accounts must differ");
        }
        if (request.amount() == null || request.amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new TransferExceptions.ValidationException("amount must be greater than 0");
        }
        String freq = request.frequency() == null ? "" : request.frequency().trim().toUpperCase();
        if (!FREQUENCIES.contains(freq)) {
            throw new TransferExceptions.ValidationException("frequency must be ONCE, DAILY, WEEKLY or MONTHLY");
        }
        if (request.nextRunDate() == null) {
            throw new TransferExceptions.ValidationException("nextRunDate is required");
        }
        String note = request.note() == null || request.note().isBlank()
                ? null
                : request.note().trim().substring(0, Math.min(200, request.note().trim().length()));

        UUID scheduleId = UUID.randomUUID();
        BigDecimal amount = request.amount().setScale(2, RoundingMode.HALF_UP);
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO transfer_schema.scheduled_transfer (
                    schedule_id, owner_subject, source_account_id, destination_account_id,
                    amount, currency, frequency, next_run_date, note, status, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, 'VND', ?, ?, ?, 'ACTIVE', ?, ?)
                """,
                scheduleId, jwt.getSubject(), request.sourceAccountId(), request.destinationAccountId(),
                amount, freq, Date.valueOf(request.nextRunDate()), note,
                Timestamp.from(now), Timestamp.from(now));

        return ResponseEntity.status(HttpStatus.CREATED).body(new ScheduledTransferResponse(
                scheduleId, request.sourceAccountId(), request.destinationAccountId(),
                amount, "VND", freq, request.nextRunDate(), note, "ACTIVE", now, now));
    }

    @PatchMapping("/{scheduleId}/status")
    public ScheduledTransferResponse updateStatus(
            @PathVariable UUID scheduleId,
            @RequestBody UpdateStatusRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        channelAuthorization.requireActivePrincipal(jwt);
        String nextStatus = request == null || request.status() == null
                ? ""
                : request.status().trim().toUpperCase();
        if (!MUTABLE_STATUSES.contains(nextStatus)) {
            throw new TransferExceptions.ValidationException("status must be ACTIVE, PAUSED or CANCELLED");
        }
        int updated = jdbc.update("""
                UPDATE transfer_schema.scheduled_transfer
                SET status = ?, updated_at = ?
                WHERE schedule_id = ? AND owner_subject = ?
                """, nextStatus, Timestamp.from(Instant.now()), scheduleId, jwt.getSubject());
        if (updated == 0) {
            throw new TransferExceptions.NotFoundException(scheduleId);
        }
        return jdbc.query("""
                SELECT schedule_id, source_account_id, destination_account_id, amount,
                       currency, frequency, next_run_date, note, status, created_at, updated_at
                FROM transfer_schema.scheduled_transfer
                WHERE schedule_id = ? AND owner_subject = ?
                """, (rs, rowNum) -> new ScheduledTransferResponse(
                rs.getObject("schedule_id", UUID.class),
                rs.getObject("source_account_id", UUID.class),
                rs.getObject("destination_account_id", UUID.class),
                rs.getBigDecimal("amount"),
                rs.getString("currency"),
                rs.getString("frequency"),
                rs.getDate("next_run_date").toLocalDate(),
                rs.getString("note"),
                rs.getString("status"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant()), scheduleId, jwt.getSubject())
                .stream()
                .findFirst()
                .orElseThrow(() -> new TransferExceptions.NotFoundException(scheduleId));
    }

    public record CreateScheduleRequest(
            UUID sourceAccountId,
            UUID destinationAccountId,
            BigDecimal amount,
            String frequency,
            LocalDate nextRunDate,
            String note) {
    }

    public record UpdateStatusRequest(String status) {
    }

    public record ScheduledTransferResponse(
            UUID scheduleId,
            UUID sourceAccountId,
            UUID destinationAccountId,
            BigDecimal amount,
            String currency,
            String frequency,
            LocalDate nextRunDate,
            String note,
            String status,
            Instant createdAt,
            Instant updatedAt) {
    }
}
