package com.banking.platform.party.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Minimal PII-safe customer summary returned by branch-scoped lookup.
 */
public record PartySummaryResponse(
        UUID partyId,
        PartyType partyType,
        PartyStatus status,
        String displayName,
        UUID managingBranchId,
        Instant createdAt) {}
