package com.banking.platform.account.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;

import com.banking.platform.account.domain.AccountResponse;
import com.banking.platform.account.domain.AccountStatus;
import com.banking.platform.account.application.port.out.AccountIdempotencyStore;
import com.banking.platform.account.application.port.out.AccountRepository;
import com.banking.platform.account.integration.PartyReference;
import com.banking.platform.account.integration.PartyReferenceClient;
import com.banking.platform.account.web.CreateAccountRequest;
import com.banking.platform.account.web.StateChangeRequest;
import com.banking.platform.account.domain.AccountEligibilityResponse;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AccountServiceTests {
    @Mock
    AccountRepository repository;

    @Mock
    AccountIdempotencyStore idempotencyStore;

    @Mock
    PartyReferenceClient partyReferenceClient;

    @Test
    void rejectsInvalidAccountRequest() {
        AccountService service = service();
        assertThatThrownBy(() -> service.create(
                new CreateAccountRequest(null, "bad"), "actor", "key", "corr"))
                .isInstanceOf(AccountService.InvalidAccountException.class);
    }

    @Test
    void requiresAnActiveIndividualPartyBeforeCreatingAccount() {
        UUID partyId = UUID.randomUUID();
        AtomicReference<String> requestHash = new AtomicReference<>();
        when(idempotencyStore.insertReservation(any(), any(), any())).thenAnswer(invocation -> {
            requestHash.set(invocation.getArgument(2));
            return 1;
        });
        when(idempotencyStore.find(any(), any())).thenAnswer(invocation ->
                Optional.of(new AccountIdempotencyStore.Record(requestHash.get(), null)));
        when(partyReferenceClient.findById(partyId, "corr")).thenReturn(Optional.of(
                new PartyReference(partyId, "ORGANIZATION", "ACTIVE")));

        assertThatThrownBy(() -> service().create(
                new CreateAccountRequest(partyId, "DEMO-ACC-001"), "actor", "key", "corr"))
                .isInstanceOf(AccountService.AccountOwnerNotEligibleException.class);
        verify(repository, never()).create(any(), any(), any());
    }

    @Test
    void replaysTheOriginalResponseAndRejectsAConflictingPayload() {
        UUID partyId = UUID.randomUUID();
        AccountResponse account = new AccountResponse(
                UUID.randomUUID(), "DEMO-ACC-001", partyId, "PAYMENT", AccountStatus.ACTIVE,
                "VND", OffsetDateTime.now(), OffsetDateTime.now());
        Map<String, AccountIdempotencyStore.Record> records = new HashMap<>();
        when(idempotencyStore.insertReservation(any(), any(), any())).thenAnswer(invocation -> {
            String actor = invocation.getArgument(0);
            String key = invocation.getArgument(1);
            String hash = invocation.getArgument(2);
            String mapKey = actor + ":" + key;
            if (records.containsKey(mapKey)) {
                return 0;
            }
            records.put(mapKey, new AccountIdempotencyStore.Record(hash, null));
            return 1;
        });
        when(idempotencyStore.find(any(), any())).thenAnswer(invocation ->
                Optional.ofNullable(records.get(invocation.getArgument(0) + ":" + invocation.getArgument(1))));
        org.mockito.Mockito.doAnswer(invocation -> {
            String mapKey = invocation.getArgument(0) + ":" + invocation.getArgument(1);
            AccountIdempotencyStore.Record existing = records.get(mapKey);
            records.put(mapKey, new AccountIdempotencyStore.Record(existing.payloadHash(),
                    invocation.getArgument(2)));
            return null;
        }).when(idempotencyStore).complete(any(), any(), any());
        when(partyReferenceClient.findById(partyId, "corr"))
                .thenReturn(Optional.of(new PartyReference(partyId, "INDIVIDUAL", "ACTIVE")));
        when(repository.create(any(), any(), any())).thenReturn(account);

        AccountService service = service();
        CreateAccountRequest request = new CreateAccountRequest(partyId, "DEMO-ACC-001");
        AccountResponse first = service.create(request, "actor", "key", "corr");
        AccountResponse replay = service.create(request, "actor", "key", "corr");

        assertThat(replay.accountId()).isEqualTo(first.accountId());
        assertThat(replay.accountNumber()).isEqualTo(first.accountNumber());
        assertThat(replay.createdAt().toInstant()).isEqualTo(first.createdAt().toInstant());
        verify(repository).create(any(), any(), any());
        verify(repository).recordCreated(account.accountId(), partyId, "actor", "corr");
        assertThatThrownBy(() -> service.create(
                new CreateAccountRequest(partyId, "DEMO-ACC-002"), "actor", "key", "corr"))
                .isInstanceOf(AccountService.IdempotencyConflictException.class);
    }

    @Test
    void returnsAccountEligibilityWithoutExposingAccountNumber() {
        UUID accountId = UUID.randomUUID();
        UUID partyId = UUID.randomUUID();
        AccountResponse account = new AccountResponse(
                accountId, "123456789", partyId, "PAYMENT", AccountStatus.BLOCKED,
                "VND", OffsetDateTime.now(), OffsetDateTime.now());
        when(repository.findById(accountId)).thenReturn(Optional.of(account));

        AccountEligibilityResponse result = service().eligibility(accountId);

        assertThat(result.accountId()).isEqualTo(accountId);
        assertThat(result.partyId()).isEqualTo(partyId);
        assertThat(result.status()).isEqualTo(AccountStatus.BLOCKED);
        assertThat(result.currency()).isEqualTo("VND");
    }

    @Test
    void eligibilityFailsClosedForUnknownAccount() {
        UUID accountId = UUID.randomUUID();
        when(repository.findById(accountId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().eligibility(accountId))
                .isInstanceOf(AccountService.AccountNotFoundException.class);
    }

    @Test
    void blocksAndRecordsStateTransition() {
        UUID accountId = UUID.randomUUID();
        UUID partyId = UUID.randomUUID();
        AccountResponse active = new AccountResponse(accountId, "123456", partyId,
                "PAYMENT", AccountStatus.ACTIVE, "VND", OffsetDateTime.now(), OffsetDateTime.now());
        AccountResponse blocked = new AccountResponse(accountId, "123456", partyId,
                "PAYMENT", AccountStatus.BLOCKED, "VND", OffsetDateTime.now(), OffsetDateTime.now());
        when(repository.findById(accountId)).thenReturn(Optional.of(active), Optional.of(blocked));
        when(repository.transition(any(), any(), any(), any(), any(), any())).thenReturn(true);

        AccountService service = service();
        AccountResponse result = service.block(accountId,
                new StateChangeRequest("risk hold"), "actor", "corr");

        verify(repository).transition(accountId, AccountStatus.ACTIVE,
                AccountStatus.BLOCKED, "risk hold", "actor", "corr");
        org.assertj.core.api.Assertions.assertThat(result.status()).isEqualTo(AccountStatus.BLOCKED);
    }

    private AccountService service() {
        return new AccountService(repository, idempotencyStore, partyReferenceClient,
                new ObjectMapper().findAndRegisterModules());
    }
}
