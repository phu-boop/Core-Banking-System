package com.banking.platform.account.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.UUID;

public record AccountBalanceResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID accountId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String currency,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String postedBalance,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) OffsetDateTime asOf) {
}
