package com.banking.platform.identityprovisioner.domain;

import java.time.Instant;
import java.util.UUID;

public record UserProvisioningRequest(
        UUID requestId,
        String requestType,
        String status,
        UUID branchId,
        UUID partyId,
        UUID targetUserId,
        UUID keycloakUserId,
        String username,
        String email,
        String firstName,
        String lastName,
        String kycReference,
        String customerRequestReference,
        UUID initialRoleVersionId,
        String note,
        String partyDataJson,
        UUID initiatorUserId,
        String initiatorActor,
        UUID decidedByUserId,
        String decidedByActor,
        String decision,
        String decisionReason,
        Instant decidedAt,
        UUID appliedByUserId,
        String appliedByActor,
        Instant appliedAt,
        UUID activatedByUserId,
        String activatedByActor,
        Instant activatedAt,
        String activationReference,
        String payloadHash,
        String correlationId,
        Instant createdAt,
        Instant updatedAt) {

    private UserProvisioningResponse toResponse() {
        return new UserProvisioningResponse(
                requestId, requestType, status, branchId, partyId, targetUserId,
                keycloakUserId, username, maskEmail(email),
                kycReference, customerRequestReference,
                initiatorUserId != null ? new UserProvisioningResponse.ActorRef(initiatorUserId, initiatorActor) : null,
                decidedByUserId != null ? new UserProvisioningResponse.DecisionInfo(
                        decision, new UserProvisioningResponse.ActorRef(decidedByUserId, decidedByActor),
                        decisionReason, decidedAt) : null,
                appliedByUserId != null ? new UserProvisioningResponse.ActorRef(appliedByUserId, appliedByActor) : null,
                appliedAt,
                activatedByUserId != null ? new UserProvisioningResponse.ActorRef(activatedByUserId, activatedByActor) : null,
                activatedAt,
                createdAt, updatedAt);
    }

    public UserProvisioningResponse toResponseForViewer(UUID viewerUserId) {
        UserProvisioningResponse response = toResponse();
        return initiatorUserId != null && initiatorUserId.equals(viewerUserId)
                ? response
                : response.withMaskedUsername();
    }

    private static String maskEmail(String email) {
        if (email == null || !email.contains("@")) return email;
        int at = email.indexOf('@');
        if (at <= 1) return "***" + email.substring(at);
        return email.charAt(0) + "***" + email.substring(at);
    }
}
