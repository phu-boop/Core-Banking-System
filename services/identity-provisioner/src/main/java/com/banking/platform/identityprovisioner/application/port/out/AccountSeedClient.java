package com.banking.platform.identityprovisioner.application.port.out;

import java.util.UUID;

public interface AccountSeedClient {
    AccountSeedResult ensureAccount(UUID partyId, String idempotencyKey, String correlationId);

    record AccountSeedResult(UUID accountId, UUID partyId, String accountNumber,
                             String accountType, String currency, String status) {}
}
