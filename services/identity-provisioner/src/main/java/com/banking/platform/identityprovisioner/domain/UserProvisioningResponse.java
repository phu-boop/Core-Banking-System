package com.banking.platform.identityprovisioner.domain;

import java.time.Instant;
import java.util.UUID;

public record UserProvisioningResponse(
        UUID requestId,
        String requestType,
        String status,
        UUID branchId,
        UUID partyId,
        UUID targetUserId,
        UUID keycloakUserId,
        String username,
        String email,
        String kycReference,
        String customerRequestReference,
        ActorRef initiator,
        DecisionInfo decision,
        ActorRef appliedBy,
        Instant appliedAt,
        ActorRef activatedBy,
        Instant activatedAt,
        Instant createdAt,
        Instant updatedAt) {

    public record ActorRef(UUID userId, String actor) {}

    public record DecisionInfo(
            String decision,
            ActorRef decidedBy,
            String reason,
            Instant decidedAt) {}

    public UserProvisioningResponse withMaskedUsername() {
        if (username == null || username.isBlank() || username.equals("***")) {
            return this;
        }
        return new UserProvisioningResponse(
                requestId, requestType, status, branchId, partyId, targetUserId,
                keycloakUserId, "***", email, kycReference, customerRequestReference,
                initiator, decision, appliedBy, appliedAt, activatedBy, activatedAt,
                createdAt, updatedAt);
    }
}
