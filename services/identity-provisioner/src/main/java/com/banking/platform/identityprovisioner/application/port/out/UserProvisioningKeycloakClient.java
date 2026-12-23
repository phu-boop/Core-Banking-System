package com.banking.platform.identityprovisioner.application.port.out;

import java.util.UUID;

/**
 * Port for creating / inspecting / enabling Keycloak users during user provisioning.
 * Unlike KeycloakAdminClient (which is scoped to the fixed Retail Seed), this port
 * is for the general user-provisioning workflow.
 */
public interface UserProvisioningKeycloakClient {

    /**
     * Create a disabled Keycloak user with UPDATE_PASSWORD required.
     * Returns the Keycloak user UUID.
     * Throws ProvisioningKeycloakException on 409 (conflict) or connectivity failure.
     */
    UUID createDisabledUser(CreateKeycloakUserRequest request);

    /** Inspect an existing Keycloak user; throws if not found. */
    KeycloakUserInfo inspectUser(UUID keycloakUserId);

    /**
     * Enable a Keycloak user. The user must be disabled with UPDATE_PASSWORD.
     * Throws ProvisioningKeycloakException on mismatch or connectivity failure.
     */
    void enableUser(UUID keycloakUserId);

    record CreateKeycloakUserRequest(
            String username,
            String email,
            String firstName,
            String lastName,
            UUID partyId,
            UUID provisioningRequestId) {}

    record KeycloakUserInfo(
            UUID keycloakUserId,
            String username,
            String email,
            boolean enabled,
            boolean passwordUpdateRequired,
            UUID partyId,
            UUID provisioningRequestId) {}

    class ProvisioningKeycloakException extends RuntimeException {
        private final String code;
        private final boolean conflict;

        public ProvisioningKeycloakException(String code, boolean conflict, String message) {
            super(message);
            this.code = code;
            this.conflict = conflict;
        }

        public ProvisioningKeycloakException(String code, boolean conflict, String message, Throwable cause) {
            super(message, cause);
            this.code = code;
            this.conflict = conflict;
        }

        public String code() { return code; }
        public boolean conflict() { return conflict; }
    }
}
