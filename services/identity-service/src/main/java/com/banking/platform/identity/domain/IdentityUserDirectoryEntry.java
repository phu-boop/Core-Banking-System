package com.banking.platform.identity.domain;

import java.util.List;
import java.util.UUID;

public record IdentityUserDirectoryEntry(
        UUID userId,
        IdentityStatus status,
        UUID partyId,
        List<IdentityRoleAssignmentSummary> assignments) {

    public IdentityUserDirectoryEntry {
        assignments = List.copyOf(assignments);
    }
}
