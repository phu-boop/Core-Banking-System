package com.banking.platform.cash.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.banking.platform.cash.application.port.out.CashRepository;
import com.banking.platform.cash.domain.CashModels.CashDecisionRequest;
import com.banking.platform.cash.domain.CashModels.CashDrawer;
import com.banking.platform.cash.domain.CashModels.CashTransactionRecord;
import com.banking.platform.cash.domain.CashModels.CreateCashRequest;
import com.banking.platform.cash.domain.CashTransactionStatus;
import com.banking.platform.cash.domain.CashTransactionType;
import com.banking.platform.cash.integration.AccountEligibilityClient;
import com.banking.platform.cash.integration.AccountEligibilityClient.StaffAccountEligibility;
import com.banking.platform.cash.integration.IdentityPrincipalClient.IdentityPrincipal;
import com.banking.platform.cash.integration.LedgerPostingClient;
import com.banking.platform.cash.integration.LedgerPostingClient.LedgerOutcomeUnknownException;
import com.banking.platform.cash.integration.LedgerPostingClient.PostedJournal;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CashServiceTests {
    private static final UUID BRANCH_ID = UUID.randomUUID();
    private static final UUID ACCOUNT_ID = UUID.randomUUID();
    private static final UUID MAKER_ID = UUID.randomUUID();

    private CashRepository repository;
    private AccountEligibilityClient accountClient;
    private LedgerPostingClient ledgerClient;
    private CashAuthorizationService authorization;
    private CashService service;

    @BeforeEach
    void setUp() {
        repository = mock(CashRepository.class);
        accountClient = mock(AccountEligibilityClient.class);
        ledgerClient = mock(LedgerPostingClient.class);
        authorization = new CashAuthorizationService(null);
        service = new CashService(repository, accountClient, ledgerClient,
                authorization, new ObjectMapper(), new BigDecimal("50000000"));
        when(repository.findOpenDrawerByBranch(BRANCH_ID)).thenReturn(Optional.of(
                new CashDrawer(UUID.randomUUID(), BRANCH_ID, UUID.randomUUID(), "VND", "OPEN")));
        when(accountClient.getEligibility(eq(ACCOUNT_ID), any())).thenReturn(
                new StaffAccountEligibility(ACCOUNT_ID, "****1234", "VND", "ACTIVE", true));
    }

    @Test
    void withdrawalAtOrAboveThresholdRequiresMakerCheckerApprovalBeforePosting() {
        IdentityPrincipal maker = new IdentityPrincipal(MAKER_ID, null, "ACTIVE", List.of());
        CashTransactionRecord result = service.submit(
                CashTransactionType.WITHDRAWAL,
                new CreateCashRequest(BRANCH_ID, ACCOUNT_ID, new BigDecimal("50000000"), "VND", "High cash"),
                "idem-high", maker, "teller-sub", "corr-1");

        assertEquals(CashTransactionStatus.PENDING_APPROVAL, result.status());
        verify(ledgerClient, never()).postJournal(any(), any(), any());
    }

    @Test
    void ledgerTimeoutKeepsUnknownWithoutReceiptOrFailedStatus() {
        IdentityPrincipal maker = new IdentityPrincipal(MAKER_ID, null, "ACTIVE", List.of());
        when(ledgerClient.postJournal(any(), any(), any()))
                .thenThrow(new LedgerOutcomeUnknownException("timeout", null));
        when(repository.findTransaction(any())).thenAnswer(inv -> Optional.of(
                new CashTransactionRecord(inv.getArgument(0), "cash:op", BRANCH_ID,
                        UUID.randomUUID(), ACCOUNT_ID, "****1234", CashTransactionType.DEPOSIT,
                        new BigDecimal("1000000"), "VND", CashTransactionStatus.UNKNOWN,
                        MAKER_ID, null, null, null, null, "corr-1",
                        Instant.now(), Instant.now(), null, null)));

        CashTransactionRecord result = service.submit(
                CashTransactionType.DEPOSIT,
                new CreateCashRequest(BRANCH_ID, ACCOUNT_ID, new BigDecimal("1000000"), "VND", "Cash in"),
                "idem-timeout", maker, "teller-sub", "corr-1");

        assertEquals(CashTransactionStatus.UNKNOWN, result.status());
        assertNull(result.receiptId());
        verify(repository, never()).insertReceipt(any());
    }

    @Test
    void depositPostsJournalAndCreatesImmutableReceipt() {
        IdentityPrincipal maker = new IdentityPrincipal(MAKER_ID, null, "ACTIVE", List.of());
        UUID journalId = UUID.randomUUID();
        UUID receiptId = UUID.randomUUID();
        when(ledgerClient.postJournal(any(), any(), any())).thenReturn(
                new PostedJournal(journalId, UUID.randomUUID(), "POSTED", OffsetDateTime.now()));
        when(repository.findTransaction(any())).thenAnswer(inv -> Optional.of(
                new CashTransactionRecord(inv.getArgument(0), "cash:op", BRANCH_ID,
                        UUID.randomUUID(), ACCOUNT_ID, "****1234", CashTransactionType.DEPOSIT,
                        new BigDecimal("1000000"), "VND", CashTransactionStatus.POSTED,
                        MAKER_ID, null, journalId, null, null, "corr-1",
                        Instant.now(), Instant.now(), Instant.now(), receiptId)));

        CashTransactionRecord result = service.submit(
                CashTransactionType.DEPOSIT,
                new CreateCashRequest(BRANCH_ID, ACCOUNT_ID, new BigDecimal("1000000"), "VND", "Cash in"),
                "idem-ok", maker, "teller-sub", "corr-1");

        assertEquals(CashTransactionStatus.POSTED, result.status());
        assertNotNull(result.receiptId());
        verify(repository).insertReceipt(any());
    }

    @Test
    void makerCannotApproveOwnHighValueWithdrawal() {
        UUID txId = UUID.randomUUID();
        CashTransactionRecord pending = new CashTransactionRecord(
                txId, "cash:" + txId, BRANCH_ID, UUID.randomUUID(), ACCOUNT_ID,
                "****1234", CashTransactionType.WITHDRAWAL, new BigDecimal("60000000"),
                "VND", CashTransactionStatus.PENDING_APPROVAL, MAKER_ID, null, null,
                null, null, "corr-1", Instant.now(), Instant.now(), null, null);
        when(repository.findTransactionForUpdate(txId)).thenReturn(Optional.of(pending));

        assertThrows(CashExceptions.CashConflictException.class,
                () -> service.decide(txId, new CashDecisionRequest("APPROVE", null),
                        new IdentityPrincipal(MAKER_ID, null, "ACTIVE", List.of()),
                        "teller-sub", "corr-1"));
        verify(ledgerClient, never()).postJournal(any(), any(), any());
    }
}
