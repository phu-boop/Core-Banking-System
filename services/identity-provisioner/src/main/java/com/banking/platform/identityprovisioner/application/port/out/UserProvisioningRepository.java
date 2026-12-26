package com.banking.platform.identityprovisioner.application.port.out;

import com.banking.platform.identityprovisioner.domain.UserProvisioningRequest;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserProvisioningRepository {

    /** Insert a new provisioning request. Returns the stored request. */
    UserProvisioningRequest insert(UserProvisioningRequest request);

    /** Find by requestId; optionally lock row FOR UPDATE. */
    Optional<UserProvisioningRequest> findById(UUID requestId, boolean forUpdate);

    /** Find by customerRequestReference (unique). */
    Optional<UserProvisioningRequest> findByCustomerRequestReference(String customerRequestReference);

    /** Find by lower(username). */
    Optional<UserProvisioningRequest> findByUsername(String username);

    /** Find by lower(email). */
    Optional<UserProvisioningRequest> findByEmail(String email);

    /** Update status and updated_at. */
    void updateStatus(UUID requestId, String status);

    /**
     * Update status in a new independent transaction.
     * Use this when the outer transaction will be rolled back due to an exception,
     * but the terminal status still needs to be persisted (e.g. self-registration
     * OTP rejections).
     */
    void updateStatusNewTransaction(UUID requestId, String status);

    /** Update status and decision fields atomically. */
    void recordDecision(
            UUID requestId,
            String status,
            String decision,
            String decisionReason,
            UUID decidedByUserId,
            String decidedByActor);

    /** Update party_id after Party creation during apply. */
    void setPartyId(UUID requestId, UUID partyId);

    /** Update keycloak_user_id after Keycloak user creation during apply. */
    void setKeycloakUserId(UUID requestId, UUID keycloakUserId);

    /** Mark request as applied (READY_TO_ACTIVATE). */
    void recordApplied(UUID requestId, UUID appliedByUserId, String appliedByActor);

    /** Mark request as PARTIAL with status. */
    void markPartial(UUID requestId);

    /**
     * Mark request as PARTIAL in a new independent transaction.
     * Use this when the outer transaction will be rolled back due to an exception,
     * but the PARTIAL status still needs to be persisted for saga retry.
     */
    void markPartialNewTransaction(UUID requestId);

    /** Mark request as COMPLETED (activated). */
    void recordActivated(
            UUID requestId,
            UUID activatedByUserId,
            String activatedByActor,
            String activationReference);

    /** List requests filtered by branchId and optional status; paged. */
    List<UserProvisioningRequest> listByBranch(
            UUID branchId, String status, int offset, int size);

    /** Count for pagination. */
    long countByBranch(UUID branchId, String status);

    // ---- Idempotency ----

    record IdempotencyRecord(
            String actor,
            String operation,
            String idempotencyKey,
            String payloadHash,
            String responseBody) {}

    Optional<IdempotencyRecord> findIdempotency(
            String actor, String operation, String idempotencyKey);

    void insertIdempotency(IdempotencyRecord record);

    // ---- Steps ----

    record StepRecord(UUID stepId, UUID requestId, String stepName, String stepStatus,
                      String externalId, String errorCode) {}

    void upsertStep(StepRecord step);

    Optional<StepRecord> findStep(UUID requestId, String stepName);

    // ---- Identity mapping ----

    /**
     * Returns true if the given userId has the specified permission with scope BRANCH
     * and the given scopeId.
     */
    boolean hasGrant(UUID userId, String permission, UUID branchId);

    // ---- Identity mapping ----

    /**
     * Insert a user_identity mapping (issuer+subject → userId, partyId).
     * Returns the userId that owns the (issuer, subject) pair after the operation —
     * whether freshly inserted or already present. The caller checks if the returned
     * userId matches the expected targetUserId to detect conflicts.
     */
    UUID ensureIdentityMapping(UUID targetUserId, String issuer, String subject, UUID partyId);

    // ---- Role assignment ----

    /**
     * Insert an ACTIVE SELF-scoped role assignment for the given userId and partyId.
     * Idempotent via ON CONFLICT DO NOTHING.
     */
    void insertInitialRoleAssignment(
            UUID targetUserId,
            UUID roleVersionId,
            UUID partyId,
            String assignedBy);

    // ---- Audit ----

    void insertAudit(
            UUID requestId,
            UUID partyId,
            UUID branchId,
            String actor,
            UUID actorUserId,
            String action,
            String result,
            String correlationId);
}
