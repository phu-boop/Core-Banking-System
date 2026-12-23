package com.banking.platform.branch.integration;

import java.util.List;
import java.util.UUID;

public record IdentityPrincipal(UUID userId, List<IdentityGrant> grants) {
    public IdentityPrincipal {
        grants = List.copyOf(grants);
    }
}
