package com.banking.platform.identityprovisioner.domain;

import java.time.Instant;
import java.util.UUID;

public record ProvisioningCommand(
        String action,
        UUID targetUserId,
        UUID roleVersionId,
        String scopeType,
        String scopeId,
        Instant validFrom,
        Instant expiresAt,
        UUID assignmentId,
        String reason,
        String ticketReference) {}
