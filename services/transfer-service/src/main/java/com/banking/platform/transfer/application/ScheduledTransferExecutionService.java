package com.banking.platform.transfer.application;

import com.banking.platform.transfer.application.port.out.ScheduledTransferRepository;
import com.banking.platform.transfer.application.port.out.ScheduledTransferRepository.ScheduledTransferItem;
import com.banking.platform.transfer.domain.RetailTransferRecord;
import com.banking.platform.transfer.domain.RetailTransferRequest;
import com.banking.platform.transfer.domain.RetailTransferType;
import com.banking.platform.transfer.domain.TransferStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class ScheduledTransferExecutionService {
    private static final Logger LOGGER = LoggerFactory.getLogger(ScheduledTransferExecutionService.class);
    private static final ZoneId BANK_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int MAX_BATCH_SIZE = 20;
    private static final Duration LEASE_DURATION = Duration.ofMinutes(2);
    private static final Duration AMBIGUOUS_RETRY_DELAY = Duration.ofMinutes(5);
    private static final Duration MISSING_BRANCH_RETRY_DELAY = Duration.ofHours(1);

    private final ScheduledTransferRepository repository;
    private final RetailTransferService retailTransferService;
    private final UUID defaultProcessingBranchId;
    private final Duration retryDelay;
    private final Clock clock;

    @Autowired
    public ScheduledTransferExecutionService(
            ScheduledTransferRepository repository,
            RetailTransferService retailTransferService,
            @Value("${transfer.scheduled.default-processing-branch-id:}") String defaultBranchId,
            @Value("${transfer.scheduled.retry-delay-minutes:15}") long retryDelayMinutes) {
        this(
                repository,
                retailTransferService,
                parseOptionalUuid(defaultBranchId),
                Duration.ofMinutes(Math.max(1L, retryDelayMinutes)),
                Clock.systemUTC());
    }

    ScheduledTransferExecutionService(
            ScheduledTransferRepository repository,
            RetailTransferService retailTransferService,
            UUID defaultProcessingBranchId,
            Duration retryDelay,
            Clock clock) {
        this.repository = repository;
        this.retailTransferService = retailTransferService;
        this.defaultProcessingBranchId = defaultProcessingBranchId;
        this.retryDelay = retryDelay;
        this.clock = clock;
    }

    public int processDueTransfers() {
        int processed = 0;
        for (int i = 0; i < MAX_BATCH_SIZE; i++) {
            Instant now = clock.instant();
            LocalDate today = LocalDate.ofInstant(now, BANK_ZONE);
            var claimed = repository.claimNextDue(today, now, now.plus(LEASE_DURATION));
            if (claimed.isEmpty()) {
                break;
            }
            executeOne(claimed.get(), now);
            processed++;
        }
        return processed;
    }

    void executeOne(ScheduledTransferItem item, Instant now) {
        UUID branchId = item.processingBranchId() != null
                ? item.processingBranchId()
                : defaultProcessingBranchId;
        if (branchId == null) {
            LOGGER.warn("Scheduled transfer skipped due to missing processing branch; scheduleId={}",
                    item.scheduleId());
            repository.markExecutionFailed(
                    item.scheduleId(),
                    null,
                    "MISSING_PROCESSING_BRANCH",
                    now.plus(MISSING_BRANCH_RETRY_DELAY),
                    now);
            return;
        }

        String idempotencyKey = idempotencyKey(item.scheduleId(), item.nextRunDate());
        String correlationId = "sched-" + item.scheduleId() + "-" + item.nextRunDate();
        RetailTransferRequest request = new RetailTransferRequest(
                RetailTransferType.INTERNAL,
                item.sourceAccountId(),
                item.destinationAccountId(),
                branchId,
                item.amount(),
                item.currency());

        try {
            RetailTransferRecord result = retailTransferService.submit(
                    request, idempotencyKey, item.ownerSubject(), correlationId);
            if (result.status() == TransferStatus.SETTLED) {
                String nextStatus = "ONCE".equals(item.frequency()) ? "COMPLETED" : "ACTIVE";
                LocalDate nextRunDate = advanceRunDate(item.nextRunDate(), item.frequency());
                repository.markExecutionSucceeded(
                        item.scheduleId(),
                        nextStatus,
                        nextRunDate,
                        result.transferId(),
                        now);
                LOGGER.info("Scheduled transfer settled; scheduleId={}, transferId={}, nextStatus={}, nextRunDate={}",
                        item.scheduleId(), result.transferId(), nextStatus, nextRunDate);
            } else if (result.status() == TransferStatus.FAILED) {
                String code = result.failureCode() == null || result.failureCode().isBlank()
                        ? "UNKNOWN"
                        : result.failureCode();
                repository.markExecutionFailed(
                        item.scheduleId(),
                        result.transferId(),
                        "TRANSFER_FAILED:" + code,
                        now.plus(retryDelay),
                        now);
                LOGGER.warn("Scheduled transfer failed; scheduleId={}, transferId={}, failureCode={}",
                        item.scheduleId(), result.transferId(), code);
            } else {
                repository.markExecutionFailed(
                        item.scheduleId(),
                        result.transferId(),
                        "TRANSFER_" + result.status().name(),
                        now.plus(AMBIGUOUS_RETRY_DELAY),
                        now);
                LOGGER.warn("Scheduled transfer outcome pending; scheduleId={}, transferId={}, status={}",
                        item.scheduleId(), result.transferId(), result.status());
            }
        } catch (RuntimeException exception) {
            String message = exception.getMessage() == null || exception.getMessage().isBlank()
                    ? exception.getClass().getSimpleName()
                    : exception.getMessage();
            repository.markExecutionFailed(
                    item.scheduleId(),
                    null,
                    message,
                    now.plus(retryDelay),
                    now);
            LOGGER.warn("Scheduled transfer execution errored; scheduleId={}, reason={}",
                    item.scheduleId(), message, exception);
        }
    }

    static String idempotencyKey(UUID scheduleId, LocalDate runDate) {
        return "sched-" + scheduleId + "-" + runDate;
    }

    static LocalDate advanceRunDate(LocalDate current, String frequency) {
        return switch (frequency) {
            case "ONCE" -> current;
            case "DAILY" -> current.plusDays(1);
            case "WEEKLY" -> current.plusWeeks(1);
            case "MONTHLY" -> current.plusMonths(1);
            default -> throw new IllegalArgumentException("Unsupported scheduled transfer frequency: " + frequency);
        };
    }

    private static UUID parseOptionalUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return UUID.fromString(raw.trim());
    }
}
