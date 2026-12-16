package com.banking.platform.identityprovisioner.application.port.out;

import java.time.OffsetDateTime;
import java.util.UUID;

public interface AccountSeedClient {
    AccountSeedResult ensureAccount(UUID partyId, String idempotencyKey, String correlationId);

    AccountSeedResult ensureSecondaryAccount(
            UUID partyId, String idempotencyKey, String correlationId);

    record AccountSeedResult(UUID accountId, UUID partyId, String accountNumber,
                             String accountType, String currency, String status,
                             OffsetDateTime createdAt, OffsetDateTime updatedAt) {}
}
