package com.banking.platform.account.domain;

import java.util.UUID;

public record AccountSummaryResponse(
        UUID accountId,
        String maskedAccountNumber,
        String accountType,
        String currency,
        AccountStatus status) {
}
