package com.banking.platform.identity.domain;

import java.time.Instant;

public record IdentityRoleAssignmentSummary(
        String roleCode,
        String displayName,
        int roleVersion,
        ScopeType scopeType,
        String scopeId,
        String status,
        Instant validFrom,
        Instant expiresAt) {}
