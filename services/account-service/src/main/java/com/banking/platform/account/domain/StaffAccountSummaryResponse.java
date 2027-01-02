package com.banking.platform.account.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

public record StaffAccountSummaryResponse(
        UUID accountId,
        String maskedAccountNumber,
        UUID partyId,
        String accountType,
        AccountStatus status,
        String currency,
        UUID branchId,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
