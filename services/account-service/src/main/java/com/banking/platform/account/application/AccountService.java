package com.banking.platform.account.application;

import com.banking.platform.account.domain.AccountResponse;
import com.banking.platform.account.domain.AccountStatus;
import com.banking.platform.account.domain.AccountListResponse;
import com.banking.platform.account.domain.AccountSummaryResponse;
import com.banking.platform.account.domain.AccountEligibilityResponse;
import com.banking.platform.account.application.port.out.AccountIdempotencyStore;
import com.banking.platform.account.application.port.out.AccountRepository;
import com.banking.platform.account.integration.PartyReference;
import com.banking.platform.account.integration.PartyReferenceClient;
import com.banking.platform.account.web.CreateAccountRequest;
import com.banking.platform.account.web.StateChangeRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {
    private static final String RETAIL_SEED_CODE = "DEMO-CUST-001";
    private static final String RETAIL_SEED_ACCOUNT_NUMBER = "DEMO-ACC-CUST-001";
    private static final String RETAIL_SECONDARY_SEED_CODE = "DEMO-CUST-001-SECONDARY";
    private static final String RETAIL_SECONDARY_ACCOUNT_NUMBER = "DEMO-ACC-CUST-002";
    private final AccountRepository repository;
    private final AccountIdempotencyStore idempotencyStore;
    private final PartyReferenceClient partyReferenceClient;
    private final ObjectMapper objectMapper;

    public AccountService(
            AccountRepository repository,
            AccountIdempotencyStore idempotencyStore,
            PartyReferenceClient partyReferenceClient,
            ObjectMapper objectMapper) {
        this.repository = repository;
        this.idempotencyStore = idempotencyStore;
        this.partyReferenceClient = partyReferenceClient;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public AccountResponse create(
            CreateAccountRequest request, String actor, String idempotencyKey, String correlationId) {
        if (request == null || request.partyId() == null
                || request.accountNumber() == null
                || !request.accountNumber().matches("[A-Za-z0-9-]{6,34}")) {
            throw new InvalidAccountException("partyId and a valid accountNumber are required");
        }
        return createValidated(request, actor, idempotencyKey, correlationId, request);
    }

    @Transactional
    public AccountResponse createRetailSeed(
            String seedCode, UUID partyId, String actor, String idempotencyKey, String correlationId) {
        String accountNumber = switch (seedCode == null ? "" : seedCode) {
            case RETAIL_SEED_CODE -> RETAIL_SEED_ACCOUNT_NUMBER;
            case RETAIL_SECONDARY_SEED_CODE -> RETAIL_SECONDARY_ACCOUNT_NUMBER;
            default -> null;
        };
        if (accountNumber == null || partyId == null) {
            throw new InvalidAccountException("Only the approved Retail seed code and a partyId are accepted");
        }
        CreateAccountRequest accountRequest = new CreateAccountRequest(partyId, accountNumber);
        return createValidated(
                accountRequest, actor, idempotencyKey, correlationId,
                new RetailSeedPayload(seedCode, partyId, accountNumber));
    }

    private AccountResponse createValidated(
            CreateAccountRequest request, String actor, String idempotencyKey,
            String correlationId, Object idempotencyPayload) {
        String normalizedKey = normalizeIdempotencyKey(idempotencyKey);
        if (actor == null || actor.isBlank()) {
            throw new InvalidAccountException("An authenticated actor is required");
        }
        String payloadHash = payloadHash(idempotencyPayload);
        int reservationInserted = idempotencyStore.insertReservation(actor, normalizedKey, payloadHash);
        var reservation = idempotencyStore.find(actor, normalizedKey)
                .orElseThrow(() -> new IllegalStateException("Account idempotency reservation is missing"));
        if (!reservation.payloadHash().equals(payloadHash)) {
            throw new IdempotencyConflictException();
        }
        if (reservationInserted == 0) {
            if (reservation.responseBody() == null) {
                throw new IdempotencyInProgressException();
            }
            return readResponse(reservation.responseBody());
        }

        requireActiveIndividualParty(request.partyId(), correlationId);
        try {
            AccountResponse response = repository.create(
                    UUID.randomUUID(), request.accountNumber().trim(), request.partyId());
            repository.recordCreated(response.accountId(), response.partyId(), actor, correlationId);
            idempotencyStore.complete(actor, normalizedKey, writeResponse(response));
            return response;
        } catch (DuplicateKeyException exception) {
            throw new DuplicateAccountException();
        }
    }

    private void requireActiveIndividualParty(UUID partyId, String correlationId) {
        PartyReference party = partyReferenceClient.findById(partyId, correlationId)
                .orElseThrow(() -> new AccountOwnerNotEligibleException());
        if (!partyId.equals(party.partyId())
                || !"INDIVIDUAL".equals(party.partyType())
                || !"ACTIVE".equals(party.status())) {
            throw new AccountOwnerNotEligibleException();
        }
    }

    private String normalizeIdempotencyKey(String key) {
        if (key == null || key.isBlank() || key.trim().length() > 128) {
            throw new InvalidIdempotencyKeyException();
        }
        return key.trim();
    }

    private String payloadHash(Object payload) {
        try {
            byte[] bytes = objectMapper.writeValueAsBytes(payload);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (JsonProcessingException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Cannot canonicalize account create request", exception);
        }
    }

    private String writeResponse(AccountResponse response) {
        try {
            return objectMapper.writeValueAsString(response);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot serialize account create response", exception);
        }
    }

    private AccountResponse readResponse(String response) {
        try {
            return objectMapper.readValue(response, AccountResponse.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Stored account idempotency response is invalid", exception);
        }
    }

    @Transactional(readOnly = true)
    public AccountResponse get(UUID accountId) {
        return repository.findById(accountId).orElseThrow(() -> new AccountNotFoundException(accountId));
    }

    @Transactional(readOnly = true)
    public AccountEligibilityResponse eligibility(UUID accountId) {
        AccountResponse account = repository.findById(accountId)
                .orElseThrow(() -> new AccountNotFoundException(accountId));
        return new AccountEligibilityResponse(
                account.accountId(), account.partyId(), account.accountType(),
                account.currency(), account.status());
    }

    @Transactional(readOnly = true)
    public AccountListResponse listForParty(UUID partyId) {
        var accounts = repository.findByPartyId(partyId).stream()
                .map(account -> new AccountSummaryResponse(
                        account.accountId(),
                        maskAccountNumber(account.accountNumber()),
                        account.accountType(),
                        account.currency(),
                        account.status()))
                .toList();
        return new AccountListResponse(accounts);
    }

    private String maskAccountNumber(String accountNumber) {
        if (accountNumber.length() <= 4) {
            return "****";
        }
        return "****" + accountNumber.substring(accountNumber.length() - 4);
    }

    @Transactional
    public AccountResponse block(UUID accountId, StateChangeRequest request,
                                 String actor, String correlationId) {
        return transition(accountId, AccountStatus.ACTIVE, AccountStatus.BLOCKED, request, actor, correlationId);
    }

    @Transactional
    public AccountResponse unblock(UUID accountId, StateChangeRequest request,
                                   String actor, String correlationId) {
        return transition(accountId, AccountStatus.BLOCKED, AccountStatus.ACTIVE, request, actor, correlationId);
    }

    private AccountResponse transition(UUID accountId, AccountStatus from, AccountStatus to,
                                       StateChangeRequest request, String actor, String correlationId) {
        AccountResponse account = get(accountId);
        if (account.status() != from) {
            throw new InvalidAccountTransitionException(account.status(), to);
        }
        String reason = request == null || request.reason() == null || request.reason().isBlank()
                ? "No reason provided" : request.reason().trim();
        if (!repository.transition(accountId, from, to, reason, actor, correlationId)) {
            throw new InvalidAccountTransitionException(account.status(), to);
        }
        return get(accountId);
    }

    public static class InvalidAccountException extends RuntimeException {
        public InvalidAccountException(String message) { super(message); }
    }
    public static class DuplicateAccountException extends RuntimeException {}
    public static class AccountOwnerNotEligibleException extends RuntimeException {
        public AccountOwnerNotEligibleException() {
            super("Account owner must be an existing ACTIVE INDIVIDUAL Party");
        }
    }
    public static class InvalidIdempotencyKeyException extends RuntimeException {
        public InvalidIdempotencyKeyException() {
            super("Idempotency-Key is required and must be at most 128 characters");
        }
    }
    public static class IdempotencyConflictException extends RuntimeException {
        public IdempotencyConflictException() {
            super("Idempotency-Key was already used with a different payload");
        }
    }
    public static class IdempotencyInProgressException extends RuntimeException {
        public IdempotencyInProgressException() {
            super("The idempotent account request is already in progress");
        }
    }
    public static class AccountNotFoundException extends RuntimeException {
        public AccountNotFoundException(UUID id) { super("Account not found: " + id); }
    }
    public static class InvalidAccountTransitionException extends RuntimeException {
        public InvalidAccountTransitionException(AccountStatus from, AccountStatus to) {
            super("Invalid account transition from " + from + " to " + to);
        }
    }

    private record RetailSeedPayload(String seedCode, UUID partyId, String accountNumber) {}
}
