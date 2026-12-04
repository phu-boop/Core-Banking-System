package com.banking.platform.identityprovisioner.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface RetailSeedStore {
    RetailSeedRun createOrLoad(
            UUID runId, String actorSubject, String idempotencyKey,
            String payloadHash, String reason, String ticketReference);

    Optional<RetailSeedRun> find(UUID runId);

    void setParty(UUID runId, UUID partyId);

    void setKeycloakUser(UUID runId, UUID keycloakUserId);

    void setAccount(UUID runId, UUID accountId);

    void setRoleRequest(UUID runId, UUID requestId, String payloadHash, String status);

    void setStatus(UUID runId, String status, String errorCode);

    void ensureIdentityMapping(UUID userId, String issuer, String subject, UUID partyId);

    boolean hasActiveRetailAssignment(UUID userId, UUID partyId, UUID roleVersionId);

    record RetailSeedRun(
            UUID runId,
            String seedCode,
            String actorSubject,
            String idempotencyKey,
            String payloadHash,
            String reason,
            String ticketReference,
            String status,
            UUID identityUserId,
            UUID partyId,
            UUID keycloakUserId,
            UUID accountId,
            UUID roleRequestId,
            String rolePayloadHash,
            String lastErrorCode,
            Instant createdAt,
            Instant updatedAt) {}
}
