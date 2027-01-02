package com.banking.platform.party.application;

import com.banking.platform.party.domain.PartyLookupResponse;
import com.banking.platform.party.domain.PartyResponse;
import com.banking.platform.party.domain.PartyStatus;
import com.banking.platform.party.domain.PartyType;
import com.banking.platform.party.application.port.out.PartyIdempotencyStore;
import com.banking.platform.party.application.port.out.PartyRepository;
import com.banking.platform.party.web.CreatePartyRequest;
import com.banking.platform.party.web.UpdatePartyRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PartyService {
    private final PartyRepository repository;
    private final PartyIdempotencyStore idempotencyStore;
    private final ObjectMapper objectMapper;

    public PartyService(
            PartyRepository repository,
            PartyIdempotencyStore idempotencyStore,
            ObjectMapper objectMapper) {
        this.repository = repository;
        this.idempotencyStore = idempotencyStore;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public PartyResponse create(CreatePartyRequest request, String actor, String idempotencyKey,
                                String correlationId) {
        validateCreate(request);
        String hash = payloadHash(request);
        String operation = "PARTY_CREATE";
        String businessScope = "CUSTOMER";
        int reservationInserted = idempotencyStore.insertReservation(
                actor, operation, businessScope, idempotencyKey, hash,
                Instant.now().plusSeconds(24L * 60 * 60));

        var reservation = idempotencyStore.find(
                actor, operation, businessScope, idempotencyKey);
        if (!reservation.isEmpty()) {
            var record = reservation.get();
            if (!record.payloadHash().equals(hash)) {
                throw new IdempotencyConflictException();
            }
            if (!record.responseBody().isBlank()) {
                try {
                    return objectMapper.readValue(record.responseBody(), PartyResponse.class);
                } catch (JsonProcessingException exception) {
                    throw new IllegalStateException("Cannot replay party create response", exception);
                }
            } else if (record.expiresAt().isBefore(Instant.now())) {
                idempotencyStore.refreshExpired(
                        actor, operation, businessScope, idempotencyKey, hash,
                        Instant.now().plusSeconds(24L * 60 * 60));
            } else if (reservationInserted == 0) {
                throw new IdempotencyInProgressException();
            }
        }
        UUID partyId = UUID.randomUUID();
        PartyResponse party = repository.create(partyId, toCommand(request));
        repository.recordAudit(actor, "PARTY_CREATE", partyId.toString(), "SUCCESS",
                correlationId, partyId, request.managingBranchId());
        try {
            idempotencyStore.complete(actor, operation, businessScope, idempotencyKey,
                    objectMapper.writeValueAsString(party));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot store party idempotency result", exception);
        }
        return party;
    }

    @Transactional(readOnly = true)
    public PartyResponse get(UUID partyId) {
        return repository.findById(partyId)
                .orElseThrow(() -> new PartyNotFoundException(partyId));
    }

    @Transactional(readOnly = true)
    public PartyLookupResponse lookupByBranch(
            UUID branchId, String query, PartyType partyType, PartyStatus status, int limit) {
        if (branchId == null) {
            throw new InvalidPartyException("branchId is required");
        }
        if (limit < 1 || limit > 50) {
            throw new InvalidPartyException("limit must be between 1 and 50");
        }
        String normalizedQuery = null;
        if (query != null) {
            String trimmed = query.trim();
            if (trimmed.length() > 100) {
                throw new InvalidPartyException("q must not exceed 100 characters");
            }
            if (!trimmed.isEmpty()) {
                normalizedQuery = trimmed;
            }
        }
        var items = repository.searchByBranch(branchId, normalizedQuery, partyType, status, limit);
        long total = repository.countByBranch(branchId, normalizedQuery, partyType, status);
        return new PartyLookupResponse(branchId, items, total);
    }

    @Transactional(readOnly = true)
    public PartyLookupResponse findDuplicates(
            UUID branchId, String displayName, PartyType partyType, String nationalIdHash) {
        if (branchId == null || partyType == null || displayName == null || displayName.isBlank()) {
            throw new InvalidPartyException("branchId, partyType and displayName are required");
        }
        String trimmedHash = nationalIdHash == null || nationalIdHash.isBlank() ? null : nationalIdHash.trim();
        var items = repository.findDuplicateCandidates(branchId, displayName.trim(), partyType, trimmedHash);
        return new PartyLookupResponse(branchId, items, items.size());
    }

    @Transactional
    public PartyResponse update(UUID partyId, UpdatePartyRequest request, String actor,
                               String correlationId) {
        if (request.displayName() == null || request.displayName().isBlank()) {
            throw new InvalidPartyException("displayName is required");
        }
        int updated = repository.update(partyId, new UpdatePartyCommand(
                request.displayName(), request.managingBranchId(), request.version()));
        if (updated == 0) {
            if (repository.findById(partyId).isEmpty()) {
                throw new PartyNotFoundException(partyId);
            }
            throw new StalePartyVersionException(partyId);
        }
        PartyResponse party = repository.findById(partyId).orElseThrow();
        repository.recordAudit(actor, "PARTY_UPDATE", partyId.toString(), "SUCCESS",
                correlationId, partyId, request.managingBranchId());
        return party;
    }

    public String payloadHash(Object payload) {
        try {
            byte[] bytes = objectMapper.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (JsonProcessingException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Cannot hash idempotency payload", exception);
        }
    }

    private CreatePartyCommand toCommand(CreatePartyRequest request) {
        CreatePartyRequest.IndividualProfileRequest profile = request.individualProfile();
        return new CreatePartyCommand(
                request.partyType(),
                request.displayName(),
                request.managingBranchId(),
                profile == null ? null : new CreatePartyCommand.IndividualProfile(
                        profile.firstName(),
                        profile.lastName(),
                        profile.dateOfBirth(),
                        profile.nationalIdHash()));
    }

    private void validateCreate(CreatePartyRequest request) {
        if (request == null || request.partyType() == null) {
            throw new InvalidPartyException("partyType is required");
        }
        if (request.displayName() == null || request.displayName().isBlank()) {
            throw new InvalidPartyException("displayName is required");
        }
        if (request.partyType().name().equals("INDIVIDUAL")
                && request.individualProfile() != null
                && request.individualProfile().nationalIdHash() != null
                && request.individualProfile().nationalIdHash().length() < 32) {
            throw new InvalidPartyException("nationalIdHash must contain at least 32 characters");
        }
    }

    public static class PartyNotFoundException extends RuntimeException {
        public PartyNotFoundException(UUID partyId) {
            super("Party not found: " + partyId);
        }
    }

    public static class InvalidPartyException extends RuntimeException {
        public InvalidPartyException(String message) {
            super(message);
        }
    }

    public static class StalePartyVersionException extends RuntimeException {
        public StalePartyVersionException(UUID partyId) {
            super("Stale party version: " + partyId);
        }
    }

    public static class IdempotencyConflictException extends RuntimeException {
        public IdempotencyConflictException() {
            super("Idempotency key was reused with a different payload");
        }
    }

    public static class IdempotencyInProgressException extends RuntimeException {
        public IdempotencyInProgressException() {
            super("The idempotent request is already in progress");
        }
    }
}
