package com.banking.platform.account.integration;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record LedgerBalance(
        UUID accountId,
        String currency,
        BigDecimal balance,
        OffsetDateTime asOf) {
}
