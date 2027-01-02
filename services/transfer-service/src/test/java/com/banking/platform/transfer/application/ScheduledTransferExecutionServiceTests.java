package com.banking.platform.transfer.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.banking.platform.transfer.application.port.out.ScheduledTransferRepository;
import com.banking.platform.transfer.application.port.out.ScheduledTransferRepository.ScheduledTransferItem;
import com.banking.platform.transfer.domain.RetailTransferRecord;
import com.banking.platform.transfer.domain.RetailTransferRequest;
import com.banking.platform.transfer.domain.RetailTransferType;
import com.banking.platform.transfer.domain.TransferStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ScheduledTransferExecutionServiceTests {
    private static final Instant FIXED_NOW = Instant.parse("2027-01-02T03:00:00Z"); // 10:00 +07:00
    private static final LocalDate TODAY_VN = LocalDate.of(2027, 1, 2);
    private static final Duration RETRY_DELAY = Duration.ofMinutes(15);

    @Mock
    ScheduledTransferRepository repository;

    @Mock
    RetailTransferService retailTransferService;

    private ScheduledTransferExecutionService service(UUID defaultBranchId) {
        return new ScheduledTransferExecutionService(
                repository,
                retailTransferService,
                defaultBranchId,
                RETRY_DELAY,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
    }

    private ScheduledTransferItem item(String frequency, LocalDate nextRunDate, UUID branchId) {
        return new ScheduledTransferItem(
                UUID.randomUUID(),
                "customer-sub-1",
                UUID.randomUUID(),
                UUID.randomUUID(),
                branchId,
                new BigDecimal("250000.00"),
                "VND",
                frequency,
                nextRunDate,
                "Tien nha",
                "ACTIVE",
                null,
                null,
                null,
                1,
                FIXED_NOW.minusSeconds(3600),
                FIXED_NOW.minusSeconds(3600));
    }

    private RetailTransferRecord transferRecord(ScheduledTransferItem item, UUID branchId,
                                                  TransferStatus status, String failureCode) {
        UUID transferId = UUID.randomUUID();
        return new RetailTransferRecord(
                transferId,
                UUID.randomUUID(),
                RetailTransferType.INTERNAL,
                item.sourceAccountId(),
                item.destinationAccountId(),
                branchId,
                item.amount(),
                "VND",
                status,
                status == TransferStatus.SETTLED ? UUID.randomUUID() : null,
                "corr",
                FIXED_NOW,
                FIXED_NOW,
                failureCode);
    }

    @Test
    void onceScheduleMarksCompletedWhenSettled() {
        UUID branchId = UUID.randomUUID();
        ScheduledTransferItem due = item("ONCE", TODAY_VN, branchId);
        RetailTransferRecord settled = transferRecord(due, branchId, TransferStatus.SETTLED, null);

        when(repository.claimNextDue(eq(TODAY_VN), eq(FIXED_NOW), eq(FIXED_NOW.plus(Duration.ofMinutes(2)))))
                .thenReturn(Optional.of(due), Optional.empty());
        when(retailTransferService.submit(any(), anyString(), eq(due.ownerSubject()), anyString()))
                .thenReturn(settled);

        int count = service(null).processDueTransfers();

        assertThat(count).isEqualTo(1);
        ArgumentCaptor<RetailTransferRequest> reqCaptor = ArgumentCaptor.forClass(RetailTransferRequest.class);
        verify(retailTransferService).submit(
                reqCaptor.capture(),
                eq("sched-" + due.scheduleId() + "-" + TODAY_VN),
                eq("customer-sub-1"),
                eq("sched-" + due.scheduleId() + "-" + TODAY_VN));
        assertThat(reqCaptor.getValue().processingBranchId()).isEqualTo(branchId);
        assertThat(reqCaptor.getValue().operationType()).isEqualTo(RetailTransferType.INTERNAL);
        verify(repository).markExecutionSucceeded(
                due.scheduleId(), "COMPLETED", TODAY_VN, settled.transferId(), FIXED_NOW);
    }

    @Test
    void recurringScheduleAdvancesNextRunDateUsingDefaultBranchFallback() {
        UUID defaultBranchId = UUID.randomUUID();
        ScheduledTransferItem due = item("MONTHLY", LocalDate.of(2027, 1, 31), null);
        RetailTransferRecord settled = transferRecord(due, defaultBranchId, TransferStatus.SETTLED, null);

        when(repository.claimNextDue(eq(TODAY_VN), eq(FIXED_NOW), any()))
                .thenReturn(Optional.of(due), Optional.empty());
        when(retailTransferService.submit(any(), anyString(), eq(due.ownerSubject()), anyString()))
                .thenReturn(settled);

        int count = service(defaultBranchId).processDueTransfers();

        assertThat(count).isEqualTo(1);
        verify(repository).markExecutionSucceeded(
                due.scheduleId(), "ACTIVE", LocalDate.of(2027, 2, 28), settled.transferId(), FIXED_NOW);
    }

    @Test
    void missingBranchDefersExecutionWithoutSubmittingTransfer() {
        ScheduledTransferItem due = item("DAILY", TODAY_VN, null);
        when(repository.claimNextDue(eq(TODAY_VN), eq(FIXED_NOW), any()))
                .thenReturn(Optional.of(due), Optional.empty());

        int count = service(null).processDueTransfers();

        assertThat(count).isEqualTo(1);
        verify(retailTransferService, never()).submit(any(), anyString(), anyString(), anyString());
        verify(repository).markExecutionFailed(
                due.scheduleId(), null, "MISSING_PROCESSING_BRANCH",
                FIXED_NOW.plus(Duration.ofHours(1)), FIXED_NOW);
    }

    @Test
    void failedTransferRecordsFailureWithoutAdvancingRunDate() {
        UUID branchId = UUID.randomUUID();
        ScheduledTransferItem due = item("WEEKLY", TODAY_VN, branchId);
        RetailTransferRecord failed = transferRecord(due, branchId, TransferStatus.FAILED, "INSUFFICIENT_FUNDS");

        when(repository.claimNextDue(eq(TODAY_VN), eq(FIXED_NOW), any()))
                .thenReturn(Optional.of(due), Optional.empty());
        when(retailTransferService.submit(any(), anyString(), eq(due.ownerSubject()), anyString()))
                .thenReturn(failed);

        int count = service(null).processDueTransfers();

        assertThat(count).isEqualTo(1);
        verify(repository, never()).markExecutionSucceeded(any(), anyString(), any(), any(), any());
        verify(repository).markExecutionFailed(
                due.scheduleId(), failed.transferId(), "TRANSFER_FAILED:INSUFFICIENT_FUNDS",
                FIXED_NOW.plus(RETRY_DELAY), FIXED_NOW);
    }

    @Test
    void unknownTransferSchedulesShortRetryWithoutAdvancingRunDate() {
        UUID branchId = UUID.randomUUID();
        ScheduledTransferItem due = item("DAILY", TODAY_VN, branchId);
        RetailTransferRecord unknown = transferRecord(due, branchId, TransferStatus.UNKNOWN, null);

        when(repository.claimNextDue(eq(TODAY_VN), eq(FIXED_NOW), any()))
                .thenReturn(Optional.of(due), Optional.empty());
        when(retailTransferService.submit(any(), anyString(), eq(due.ownerSubject()), anyString()))
                .thenReturn(unknown);

        service(null).processDueTransfers();

        verify(repository, never()).markExecutionSucceeded(any(), anyString(), any(), any(), any());
        verify(repository).markExecutionFailed(
                due.scheduleId(), unknown.transferId(), "TRANSFER_UNKNOWN",
                FIXED_NOW.plus(Duration.ofMinutes(5)), FIXED_NOW);
    }

    @Test
    void runtimeExceptionIsIsolatedAndBatchContinues() {
        UUID branchId = UUID.randomUUID();
        ScheduledTransferItem first = item("DAILY", TODAY_VN, branchId);
        ScheduledTransferItem second = item("DAILY", TODAY_VN, branchId);
        RetailTransferRecord settledSecond = transferRecord(second, branchId, TransferStatus.SETTLED, null);

        when(repository.claimNextDue(eq(TODAY_VN), eq(FIXED_NOW), any()))
                .thenReturn(Optional.of(first), Optional.of(second), Optional.empty());
        when(retailTransferService.submit(any(), eq("sched-" + first.scheduleId() + "-" + TODAY_VN), anyString(), anyString()))
                .thenThrow(new TransferExceptions.ValidationException("LIMIT_PER_TXN_EXCEEDED"));
        when(retailTransferService.submit(any(), eq("sched-" + second.scheduleId() + "-" + TODAY_VN), anyString(), anyString()))
                .thenReturn(settledSecond);

        int count = service(null).processDueTransfers();

        assertThat(count).isEqualTo(2);
        verify(repository).markExecutionFailed(
                eq(first.scheduleId()), isNull(), eq("LIMIT_PER_TXN_EXCEEDED"),
                eq(FIXED_NOW.plus(RETRY_DELAY)), eq(FIXED_NOW));
        verify(repository).markExecutionSucceeded(
                second.scheduleId(), "ACTIVE", TODAY_VN.plusDays(1), settledSecond.transferId(), FIXED_NOW);
    }

    @Test
    void advanceRunDateSupportsAllFrequencies() {
        LocalDate base = LocalDate.of(2027, 1, 2);
        assertThat(ScheduledTransferExecutionService.advanceRunDate(base, "ONCE")).isEqualTo(base);
        assertThat(ScheduledTransferExecutionService.advanceRunDate(base, "DAILY")).isEqualTo(LocalDate.of(2027, 1, 3));
        assertThat(ScheduledTransferExecutionService.advanceRunDate(base, "WEEKLY")).isEqualTo(LocalDate.of(2027, 1, 9));
        assertThat(ScheduledTransferExecutionService.advanceRunDate(base, "MONTHLY")).isEqualTo(LocalDate.of(2027, 2, 2));
    }
}
