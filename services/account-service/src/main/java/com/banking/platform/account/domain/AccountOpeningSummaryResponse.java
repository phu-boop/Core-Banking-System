package com.banking.platform.account.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

public record AccountOpeningSummaryResponse(
        UUID requestId,
        AccountOpeningStatus status,
        UUID partyId,
        UUID branchId,
        String maskedAccountNumber,
        String accountType,
        String currency,
        String kycReference,
        String customerRequestReference,
        UUID accountId,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
