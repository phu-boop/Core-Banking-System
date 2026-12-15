package com.banking.platform.transfer.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.banking.platform.transfer.domain.RetailTransferRecord;
import com.banking.platform.transfer.domain.RetailTransferRequest;
import com.banking.platform.transfer.domain.RetailTransferType;
import com.banking.platform.transfer.domain.TransferStatus;
import com.banking.platform.transfer.integration.LedgerExecutionClient;
import com.banking.platform.transfer.integration.AccountEligibilityClient;
import com.banking.platform.transfer.integration.IdentityPrincipalClient;
import com.banking.platform.transfer.application.port.out.RetailTransferRepository;
import com.banking.platform.transfer.application.port.out.RetailTransferRepository.RetailIdempotencyRecord;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;

@ExtendWith(MockitoExtension.class)
class RetailTransferServiceTests {
    @Mock
    RetailTransferRepository repository;

    @Mock
    LedgerExecutionClient ledger;
    @Mock
    AccountEligibilityClient accounts;
    @Mock
    IdentityPrincipalClient identity;

    @Test
    void settledAfterLedgerPost() {
        UUID transferId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        UUID journalId = UUID.randomUUID();
        RetailTransferRequest request = validRequest();
        when(repository.findReplay(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(Optional.empty());
        when(ledger.postInternalJournal(any(), any(), any(), any(), anyString(), anyString()))
                .thenReturn(journalId);
        when(repository.find(any())).thenAnswer(invocation -> {
            UUID id = invocation.getArgument(0);
            return Optional.of(new RetailTransferRecord(
                    id, transactionId, RetailTransferType.INTERNAL,
                    request.sourceAccountId(), request.destinationAccountId(),
                    request.processingBranchId(), request.amount(), "VND",
                    TransferStatus.SETTLED, journalId, "corr",
                    java.time.Instant.now(), java.time.Instant.now()));
        });

        RetailTransferService service = new RetailTransferService(repository, ledger);
        RetailTransferRecord result = service.submit(request, "idem-1", "maker", "corr");

        assertThat(result.status()).isEqualTo(TransferStatus.SETTLED);
        assertThat(result.ledgerJournalId()).isEqualTo(journalId);
        verify(repository).saveIdempotency(anyString(), anyString(), anyString(),
                anyString(), anyString(), any());
    }

    @Test
    void rejectsRetailTransferWhenDestinationBelongsToAnotherParty() {
        RetailTransferRequest request = validRequest();
        UUID partyId = UUID.randomUUID();
        when(repository.findReplay(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(Optional.empty());
        when(identity.get("access-token")).thenReturn(
                new IdentityPrincipalClient.IdentityPrincipal(
                        UUID.randomUUID(), partyId, java.util.List.of()));
        when(accounts.get(request.sourceAccountId(), "access-token")).thenReturn(
                new AccountEligibilityClient.AccountEligibilityResponse(
                        request.sourceAccountId(), partyId, "PAYMENT", "VND", "ACTIVE"));
        when(accounts.get(request.destinationAccountId(), "access-token")).thenReturn(
                new AccountEligibilityClient.AccountEligibilityResponse(
                        request.destinationAccountId(), UUID.randomUUID(),
                        "PAYMENT", "VND", "ACTIVE"));

        RetailTransferService service =
                new RetailTransferService(repository, ledger, accounts, identity);
        assertThatThrownBy(() -> service.submit(
                request, "idem-1", "maker", "corr", "access-token"))
                .isInstanceOf(TransferExceptions.ConflictException.class);
        verify(ledger, never()).postInternalJournal(
                any(), any(), any(), any(), anyString(), anyString());
    }

    @Test
    void reconcileSettlesProcessingTransferFromVerifiedLedgerJournal() {
        UUID transferId = UUID.randomUUID();
        UUID journalId = UUID.randomUUID();
        RetailTransferRecord processing = new RetailTransferRecord(
                transferId, UUID.randomUUID(), RetailTransferType.INTERNAL,
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("100.00"), "VND", TransferStatus.PROCESSING,
                null, "corr", java.time.Instant.now(), java.time.Instant.now());
        when(repository.find(transferId)).thenReturn(Optional.of(processing));
        when(repository.findIdempotencyKey(transferId)).thenReturn(Optional.of("idem-1"));
        when(ledger.getByOperationKey("idem-1")).thenReturn(
                new LedgerExecutionClient.LedgerOperationResponse(journalId, "POSTED"));
        when(repository.find(transferId)).thenReturn(Optional.of(processing), Optional.of(
                new RetailTransferRecord(
                        processing.transferId(), processing.transactionId(),
                        processing.operationType(), processing.sourceAccountId(),
                        processing.destinationAccountId(), processing.processingBranchId(),
                        processing.amount(), processing.currency(), TransferStatus.SETTLED,
                        journalId, processing.correlationId(),
                        processing.createdAt(), java.time.Instant.now())));

        RetailTransferService service = new RetailTransferService(repository, ledger);
        RetailTransferRecord result =
                service.reconcile(transferId, "maker", "corr");

        assertThat(result.status()).isEqualTo(TransferStatus.SETTLED);
        verify(repository).updateStatus(transferId, TransferStatus.SETTLED, journalId);
    }

    @Test
    void reconcileRetriesPostWithSameOperationKeyWhenLedgerHasNoJournal() {
        UUID transferId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        UUID sourceAccountId = UUID.randomUUID();
        UUID destinationAccountId = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        UUID journalId = UUID.randomUUID();
        BigDecimal amount = new BigDecimal("100.00");
        RetailTransferRecord processing = new RetailTransferRecord(
                transferId, transactionId, RetailTransferType.INTERNAL,
                sourceAccountId, destinationAccountId, branchId, amount, "VND",
                TransferStatus.PROCESSING, null, "corr",
                java.time.Instant.now(), java.time.Instant.now());
        RetailTransferRecord settled = new RetailTransferRecord(
                transferId, transactionId, RetailTransferType.INTERNAL,
                sourceAccountId, destinationAccountId, branchId, amount, "VND",
                TransferStatus.SETTLED, journalId, "corr",
                processing.createdAt(), java.time.Instant.now());
        when(repository.find(transferId))
                .thenReturn(Optional.of(processing), Optional.of(settled));
        when(repository.findIdempotencyKey(transferId)).thenReturn(Optional.of("idem-1"));
        when(ledger.getByOperationKey("idem-1")).thenThrow(notFound());
        when(ledger.postInternalJournal(
                transactionId, sourceAccountId, destinationAccountId,
                amount, "idem-1", "corr")).thenReturn(journalId);

        RetailTransferService service = new RetailTransferService(repository, ledger);
        RetailTransferRecord result = service.reconcile(transferId, "maker", "corr");

        assertThat(result.status()).isEqualTo(TransferStatus.SETTLED);
        assertThat(result.ledgerJournalId()).isEqualTo(journalId);
        verify(ledger).postInternalJournal(
                transactionId, sourceAccountId, destinationAccountId,
                amount, "idem-1", "corr");
        verify(repository).updateStatus(transferId, TransferStatus.SETTLED, journalId);
        verify(repository).audit(
                transferId, "maker", "LEDGER_RECONCILE", "SETTLED", "corr");
    }

    @Test
    void reconcileRemainsProcessingWhenRetryPostTimesOut() {
        UUID transferId = UUID.randomUUID();
        RetailTransferRecord processing = processingTransfer(transferId);
        when(repository.find(transferId)).thenReturn(Optional.of(processing));
        when(repository.findIdempotencyKey(transferId)).thenReturn(Optional.of("idem-1"));
        when(ledger.getByOperationKey("idem-1")).thenThrow(notFound());
        when(ledger.postInternalJournal(any(), any(), any(), any(), anyString(), anyString()))
                .thenThrow(new ResourceAccessException("timeout"));

        RetailTransferService service = new RetailTransferService(repository, ledger);
        RetailTransferRecord result = service.reconcile(transferId, "maker", "corr");

        assertThat(result).isEqualTo(processing);
        verify(repository, never()).updateStatus(
                transferId, TransferStatus.SETTLED, null);
        verify(repository, never()).updateStatus(
                transferId, TransferStatus.FAILED, null);
    }

    @Test
    void reconcileMarksTransferFailedWhenRetryReportsInsufficientFunds() {
        UUID transferId = UUID.randomUUID();
        RetailTransferRecord processing = processingTransfer(transferId);
        RetailTransferRecord failed = new RetailTransferRecord(
                processing.transferId(), processing.transactionId(),
                processing.operationType(), processing.sourceAccountId(),
                processing.destinationAccountId(), processing.processingBranchId(),
                processing.amount(), processing.currency(), TransferStatus.FAILED,
                null, processing.correlationId(), processing.createdAt(),
                java.time.Instant.now());
        when(repository.find(transferId))
                .thenReturn(Optional.of(processing), Optional.of(failed));
        when(repository.findIdempotencyKey(transferId)).thenReturn(Optional.of("idem-1"));
        when(ledger.getByOperationKey("idem-1")).thenThrow(notFound());
        when(ledger.postInternalJournal(any(), any(), any(), any(), anyString(), anyString()))
                .thenThrow(HttpClientErrorException.create(
                        HttpStatus.UNPROCESSABLE_ENTITY, "Insufficient funds",
                        HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8));

        RetailTransferService service = new RetailTransferService(repository, ledger);
        RetailTransferRecord result = service.reconcile(transferId, "maker", "corr");

        assertThat(result.status()).isEqualTo(TransferStatus.FAILED);
        verify(repository).updateStatus(transferId, TransferStatus.FAILED, null);
        verify(repository).audit(
                transferId, "maker", "LEDGER_RECONCILE", "FAILED", "corr");
    }

    @Test
    void conflictingIdempotencyPayloadIsRejected() {
        RetailTransferRequest request = validRequest();
        when(repository.findReplay(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(Optional.of(new RetailIdempotencyRecord(
                        UUID.randomUUID(), "different-hash")));

        RetailTransferService service = new RetailTransferService(repository, ledger);
        assertThatThrownBy(() -> service.submit(request, "idem-1", "maker", "corr"))
                .isInstanceOf(TransferExceptions.ConflictException.class);
        verify(ledger, never()).postInternalJournal(any(), any(), any(), any(), anyString(), anyString());
    }

    @Test
    void ledgerTimeoutRemainsProcessing() {
        UUID transactionId = UUID.randomUUID();
        RetailTransferRequest request = validRequest();
        when(repository.findReplay(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(Optional.empty());
        when(ledger.postInternalJournal(any(), any(), any(), any(), anyString(), anyString()))
                .thenThrow(new ResourceAccessException("timeout"));
        when(repository.find(any())).thenAnswer(invocation -> {
            UUID id = invocation.getArgument(0);
            return Optional.of(new RetailTransferRecord(
                    id, transactionId, RetailTransferType.INTERNAL,
                    request.sourceAccountId(), request.destinationAccountId(),
                    request.processingBranchId(), request.amount(), "VND",
                    TransferStatus.PROCESSING, null, "corr",
                    java.time.Instant.now(), java.time.Instant.now()));
        });

        RetailTransferService service = new RetailTransferService(repository, ledger);
        assertThat(service.submit(request, "idem-1", "maker", "corr").status())
                .isEqualTo(TransferStatus.PROCESSING);
    }

    private RetailTransferRequest validRequest() {
        return new RetailTransferRequest(
                RetailTransferType.INTERNAL,
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                new BigDecimal("100.00"),
                "VND");
    }

    private RetailTransferRecord processingTransfer(UUID transferId) {
        return new RetailTransferRecord(
                transferId, UUID.randomUUID(), RetailTransferType.INTERNAL,
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("100.00"), "VND", TransferStatus.PROCESSING,
                null, "corr", java.time.Instant.now(), java.time.Instant.now());
    }

    private HttpClientErrorException notFound() {
        return HttpClientErrorException.create(
                HttpStatus.NOT_FOUND, "Not Found", HttpHeaders.EMPTY,
                new byte[0], StandardCharsets.UTF_8);
    }
}
