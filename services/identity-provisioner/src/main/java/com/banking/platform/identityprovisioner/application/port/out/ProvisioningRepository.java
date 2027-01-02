package com.banking.platform.identityprovisioner.application.port.out;

import com.banking.platform.identityprovisioner.domain.ProvisioningCommand;
import com.banking.platform.identityprovisioner.domain.ProvisioningResponse;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProvisioningRepository {
    Optional<Operator> findActiveOperator(String issuer, String subject);

    Optional<Target> findActiveTarget(UUID userId);

    Optional<RoleVersion> findAssignableRoleVersion(UUID roleVersionId);

    List<AssignableRoleVersion> findAssignableRoleVersions();

    Optional<Assignment> findActiveAssignment(UUID assignmentId, UUID targetUserId);

    Optional<StoredRequest> findByActorAndIdempotencyKey(
            String actorSubject, String idempotencyKey);

    Optional<StoredRequest> findRequest(UUID requestId, boolean forUpdate);

    List<StoredRequest> listRequests(String status, int offset, int limit);

    long countRequests(String status);

    List<AssignmentSummary> findActiveAssignmentsByUser(UUID targetUserId);

    SubmissionResult insertRequest(
            UUID requestId, String idempotencyKey, String actorSubject, UUID targetUserId,
            String action, ProvisioningCommand command, String payloadHash, String correlationId);

    int insertApproval(UUID approvalId, UUID requestId, String approverSubject,
                       UUID approverUserId, String payloadHash);

    Optional<UUID> findApproverUserId(UUID requestId);

    void updateRequestStatus(UUID requestId, String status);

    void createOperation(UUID operationId, UUID requestId, String correlationId);

    void completeOperation(UUID requestId);

    UUID insertRoleAssignment(StoredRequest request, UUID actorUserId, ProvisioningCommand command);

    int revokeAssignment(StoredRequest request, UUID actorUserId, ProvisioningCommand command);

    void insertAudit(String actorSubject, String approverSubject, UUID targetUserId,
                     String action, String beforeState, String afterState, String reason,
                     String ticketReference, String result, String correlationId);

    boolean isCompleted(UUID requestId);

    record Operator(UUID userId, UUID partyId) {
    }

    record Target(UUID userId, UUID partyId, String status) {
    }

    record RoleVersion(UUID roleVersionId, String roleCode,
                       long permissionCount, long activePermissionCount) {
    }

    record AssignableRoleVersion(UUID roleVersionId, String roleCode, String displayName,
                                 String category, int version, String status) {
    }

    record Assignment(UUID assignmentId, UUID userId, UUID roleVersionId,
                      String scopeType, String scopeId, String status,
                      Instant validFrom, Instant expiresAt) {
    }

    record AssignmentSummary(UUID assignmentId, UUID userId, UUID roleVersionId,
                             String roleCode, int version, String scopeType,
                             String scopeId, String status,
                             Instant validFrom, Instant expiresAt) {
    }

    record StoredRequest(UUID requestId, String action, String actorSubject,
                         UUID targetUserId, String payloadJson, String payloadHash,
                         String reason, String ticketReference, String status,
                         Instant submittedAt, String correlationId) {
        public ProvisioningResponse response() {
            return new ProvisioningResponse(requestId, action, status, payloadHash,
                    targetUserId, reason, ticketReference, submittedAt, correlationId);
        }
    }

    record SubmissionResult(StoredRequest request, boolean created) {
    }
}
