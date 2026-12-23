package com.banking.platform.account.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

public record AccountBalanceResponse(
        UUID accountId,
        String currency,
        String postedBalance,
        OffsetDateTime asOf) {
}
