package com.banking.platform.account.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

public record AccountOpeningResponse(
        UUID requestId,
        AccountOpeningStatus status,
        UUID partyId,
        UUID branchId,
        String maskedAccountNumber,
        String accountType,
        String currency,
        String kycReference,
        String customerRequestReference,
        String note,
        UUID accountId,
        ActorSummary initiator,
        DecisionSummary decision,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {

    public record ActorSummary(UUID userId, String actor) {}

    public record DecisionSummary(
            AccountOpeningDecisionType decision,
            ActorSummary decidedBy,
            String reason,
            OffsetDateTime decidedAt) {}
}
