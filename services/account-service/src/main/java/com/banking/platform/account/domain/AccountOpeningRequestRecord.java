package com.banking.platform.account.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

public record AccountOpeningRequestRecord(
        UUID requestId,
        UUID partyId,
        UUID branchId,
        String accountNumber,
        String accountType,
        String currency,
        AccountOpeningStatus status,
        String kycReference,
        String customerRequestReference,
        String note,
        UUID initiatorUserId,
        String initiatorActor,
        UUID decidedByUserId,
        String decidedByActor,
        AccountOpeningDecisionType decision,
        String decisionReason,
        OffsetDateTime decidedAt,
        UUID accountId,
        String correlationId,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
