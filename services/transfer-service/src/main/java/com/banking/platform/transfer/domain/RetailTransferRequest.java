package com.banking.platform.transfer.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.UUID;

public record RetailTransferRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) RetailTransferType operationType,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID sourceAccountId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID destinationAccountId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID processingBranchId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal amount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String currency) {
}
