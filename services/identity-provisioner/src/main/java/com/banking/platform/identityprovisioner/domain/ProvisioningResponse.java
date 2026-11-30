package com.banking.platform.identityprovisioner.domain;

import java.time.Instant;
import java.util.UUID;

public record ProvisioningResponse(
        UUID requestId,
        String action,
        String status,
        String payloadHash,
        UUID targetUserId,
        String reason,
        String ticketReference,
        Instant submittedAt,
        String correlationId) {}
