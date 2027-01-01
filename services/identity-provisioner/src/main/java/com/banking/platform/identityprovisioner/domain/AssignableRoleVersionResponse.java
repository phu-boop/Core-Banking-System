package com.banking.platform.identityprovisioner.domain;

import java.util.UUID;

public record AssignableRoleVersionResponse(
        UUID roleVersionId,
        String roleCode,
        String displayName,
        String category,
        int version,
        String status) {
}
