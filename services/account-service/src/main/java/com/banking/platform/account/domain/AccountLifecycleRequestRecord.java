package com.banking.platform.account.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

public record AccountLifecycleRequestRecord(
        UUID requestId,
        UUID accountId,
        UUID partyId,
        UUID branchId,
        AccountLifecycleAction action,
        AccountStatus fromStatus,
        AccountStatus targetStatus,
        AccountOpeningStatus status,
        String reason,
        UUID initiatorUserId,
        String initiatorActor,
        UUID decidedByUserId,
        String decidedByActor,
        AccountOpeningDecisionType decision,
        String decisionReason,
        OffsetDateTime decidedAt,
        String correlationId,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {}
