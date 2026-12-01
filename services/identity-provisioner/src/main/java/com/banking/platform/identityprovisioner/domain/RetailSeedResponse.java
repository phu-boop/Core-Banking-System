package com.banking.platform.identityprovisioner.domain;

import java.time.Instant;
import java.util.UUID;

public record RetailSeedResponse(
        UUID runId,
        String seedCode,
        String status,
        UUID partyId,
        UUID identityUserId,
        UUID keycloakUserId,
        UUID accountId,
        UUID roleRequestId,
        String rolePayloadHash,
        String lastErrorCode,
        Instant updatedAt) {}
