package com.banking.platform.identityprovisioner.domain;

import java.util.UUID;

public record ProvisioningPreview(
        String action,
        UUID targetUserId,
        String targetStatus,
        UUID roleVersionId,
        String roleCode,
        String scopeType,
        String scopeId,
        boolean secondApprovalRequired,
        String payloadHash) {}
