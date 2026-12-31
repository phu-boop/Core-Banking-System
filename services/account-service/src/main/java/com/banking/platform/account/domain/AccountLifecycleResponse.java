package com.banking.platform.account.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

public record AccountLifecycleResponse(
        UUID requestId,
        UUID accountId,
        String maskedAccountNumber,
        UUID partyId,
        UUID branchId,
        AccountLifecycleAction action,
        AccountStatus fromStatus,
        AccountStatus targetStatus,
        AccountOpeningStatus status,
        String reason,
        ActorSummary initiator,
        DecisionSummary decision,
        String correlationId,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {

    public record ActorSummary(UUID userId) {}

    public record DecisionSummary(
            AccountOpeningDecisionType decision,
            String reason,
            UUID decidedByUserId,
            OffsetDateTime decidedAt) {}
}
