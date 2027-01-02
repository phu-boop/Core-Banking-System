package com.banking.platform.transfer.web;

import com.banking.platform.transfer.application.ChannelAuthorizationService;
import com.banking.platform.transfer.application.TransferExceptions;
import com.banking.platform.transfer.application.port.out.ScheduledTransferRepository;
import com.banking.platform.transfer.application.port.out.ScheduledTransferRepository.ScheduledTransferItem;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/scheduled-transfers")
public class ScheduledTransferController {
    private static final Set<String> FREQUENCIES = Set.of("ONCE", "DAILY", "WEEKLY", "MONTHLY");
    private static final Set<String> MUTABLE_STATUSES = Set.of("ACTIVE", "PAUSED", "CANCELLED");

    private final ScheduledTransferRepository repository;
    private final ChannelAuthorizationService channelAuthorization;

    public ScheduledTransferController(
            ScheduledTransferRepository repository,
            ChannelAuthorizationService channelAuthorization) {
        this.repository = repository;
        this.channelAuthorization = channelAuthorization;
    }

    @GetMapping
    public List<ScheduledTransferResponse> list(@AuthenticationPrincipal Jwt jwt) {
        channelAuthorization.requireActivePrincipal(jwt);
        return repository.findByOwner(jwt.getSubject()).stream()
                .map(ScheduledTransferController::toResponse)
                .toList();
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
        if (request.processingBranchId() != null) {
            channelAuthorization.requireP2pSubmit(jwt, request.processingBranchId(), request.sourceAccountId());
        }
        String note = request.note() == null || request.note().isBlank()
                ? null
                : request.note().trim().substring(0, Math.min(200, request.note().trim().length()));

        UUID scheduleId = UUID.randomUUID();
        BigDecimal amount = request.amount().setScale(2, RoundingMode.HALF_UP);
        Instant now = Instant.now();
        ScheduledTransferItem item = new ScheduledTransferItem(
                scheduleId,
                jwt.getSubject(),
                request.sourceAccountId(),
                request.destinationAccountId(),
                request.processingBranchId(),
                amount,
                "VND",
                freq,
                request.nextRunDate(),
                note,
                "ACTIVE",
                null,
                null,
                null,
                0,
                now,
                now);
        repository.insert(item);
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(item));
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
        int updated = repository.updateStatus(scheduleId, jwt.getSubject(), nextStatus, Instant.now());
        if (updated == 0) {
            throw new TransferExceptions.NotFoundException(scheduleId);
        }
        return repository.findByIdAndOwner(scheduleId, jwt.getSubject())
                .map(ScheduledTransferController::toResponse)
                .orElseThrow(() -> new TransferExceptions.NotFoundException(scheduleId));
    }

    @PatchMapping("/{scheduleId}")
    public ScheduledTransferResponse update(
            @PathVariable UUID scheduleId,
            @RequestBody UpdateScheduleRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        channelAuthorization.requireActivePrincipal(jwt);
        ScheduledTransferItem existing = repository.findByIdAndOwner(scheduleId, jwt.getSubject())
                .orElseThrow(() -> new TransferExceptions.NotFoundException(scheduleId));
        UUID destinationAccountId = request == null || request.destinationAccountId() == null
                ? existing.destinationAccountId()
                : request.destinationAccountId();
        if (destinationAccountId.equals(existing.sourceAccountId())) {
            throw new TransferExceptions.ValidationException("source and destination accounts must differ");
        }
        BigDecimal amount = request == null || request.amount() == null
                ? existing.amount()
                : request.amount();
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new TransferExceptions.ValidationException("amount must be greater than 0");
        }
        String frequency = request == null || request.frequency() == null
                ? existing.frequency()
                : request.frequency().trim().toUpperCase();
        if (!FREQUENCIES.contains(frequency)) {
            throw new TransferExceptions.ValidationException("frequency must be ONCE, DAILY, WEEKLY or MONTHLY");
        }
        LocalDate nextRunDate = request == null || request.nextRunDate() == null
                ? existing.nextRunDate()
                : request.nextRunDate();
        String note = request == null || request.note() == null
                ? existing.note()
                : request.note().trim();
        note = note == null || note.isBlank()
                ? null
                : note.substring(0, Math.min(200, note.length()));
        int updated = repository.updateSchedule(
                scheduleId,
                jwt.getSubject(),
                destinationAccountId,
                amount.setScale(2, RoundingMode.HALF_UP),
                frequency,
                nextRunDate,
                note,
                Instant.now());
        if (updated == 0) {
            throw new TransferExceptions.NotFoundException(scheduleId);
        }
        return repository.findByIdAndOwner(scheduleId, jwt.getSubject())
                .map(ScheduledTransferController::toResponse)
                .orElseThrow(() -> new TransferExceptions.NotFoundException(scheduleId));
    }

    @DeleteMapping("/{scheduleId}")
    public ResponseEntity<Void> delete(
            @PathVariable UUID scheduleId,
            @AuthenticationPrincipal Jwt jwt) {
        channelAuthorization.requireActivePrincipal(jwt);
        int deleted = repository.deleteSchedule(scheduleId, jwt.getSubject());
        if (deleted == 0) {
            throw new TransferExceptions.NotFoundException(scheduleId);
        }
        return ResponseEntity.noContent().build();
    }

    private static ScheduledTransferResponse toResponse(ScheduledTransferItem item) {
        return new ScheduledTransferResponse(
                item.scheduleId(),
                item.sourceAccountId(),
                item.destinationAccountId(),
                item.amount(),
                item.currency(),
                item.frequency(),
                item.nextRunDate(),
                item.note(),
                item.status(),
                item.lastExecutedAt(),
                item.lastTransferId(),
                item.lastError(),
                item.attemptCount(),
                item.createdAt(),
                item.updatedAt());
    }

    public record CreateScheduleRequest(
            UUID sourceAccountId,
            UUID destinationAccountId,
            UUID processingBranchId,
            BigDecimal amount,
            String frequency,
            LocalDate nextRunDate,
            String note) {
    }

    public record UpdateStatusRequest(String status) {
    }

    public record UpdateScheduleRequest(
            UUID destinationAccountId,
            BigDecimal amount,
            String frequency,
            LocalDate nextRunDate,
            String note) {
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
            Instant lastExecutedAt,
            UUID lastTransferId,
            String lastError,
            int attemptCount,
            Instant createdAt,
            Instant updatedAt) {
    }
}
