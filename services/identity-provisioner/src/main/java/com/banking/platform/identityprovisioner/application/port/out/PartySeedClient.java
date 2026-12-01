package com.banking.platform.identityprovisioner.application.port.out;

import java.util.UUID;

public interface PartySeedClient {
    PartySeedResult ensureParty(String idempotencyKey, String correlationId);

    record PartySeedResult(UUID partyId, String partyType, String status) {}
}
