package com.banking.platform.account.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

public record AccountSummaryResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID accountId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String maskedAccountNumber,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String accountType,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String currency,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AccountStatus status) {
}
