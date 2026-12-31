package com.banking.platform.notification.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

public record NotificationInboxItem(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID notificationId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String templateCode,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String resourceType,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID resourceId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String failureCode,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String correlationId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant createdAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant readAt) {
}
