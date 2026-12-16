package com.banking.platform.account.domain;

import java.util.UUID;

public record AccountEligibilityResponse(
        UUID accountId,
        UUID partyId,
        String accountType,
        String currency,
        AccountStatus status) {
}
