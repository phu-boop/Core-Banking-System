package com.banking.platform.party.application.port.out;

import java.time.Instant;
import java.util.Optional;

public interface PartyIdempotencyStore {
    int insertReservation(
            String actor,
            String operation,
            String businessScope,
            String idempotencyKey,
            String payloadHash,
            Instant expiresAt);

    Optional<PartyIdempotencyRecord> find(
            String actor,
            String operation,
            String businessScope,
            String idempotencyKey);

    void refreshExpired(
            String actor,
            String operation,
            String businessScope,
            String idempotencyKey,
            String payloadHash,
            Instant expiresAt);

    void complete(
            String actor,
            String operation,
            String businessScope,
            String idempotencyKey,
            String responseBody);
}
