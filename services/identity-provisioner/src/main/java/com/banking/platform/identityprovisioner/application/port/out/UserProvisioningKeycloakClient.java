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

    /**
     * Trigger a Keycloak execute-actions-email with {@code ["UPDATE_PASSWORD"]} for the
     * given user. The user must already be enabled before calling this method.
     *
     * <p>Throws {@link ProvisioningKeycloakException} on failure:
     * <ul>
     *   <li>400 → code {@code KEYCLOAK_BAD_REQUEST}, retryable=false (config error)</li>
     *   <li>401/403 → code {@code KEYCLOAK_UNAUTHORIZED}, retryable=false</li>
     *   <li>404 → code {@code KEYCLOAK_USER_NOT_FOUND}, retryable=false</li>
     *   <li>5xx/network → code {@code KEYCLOAK_UNAVAILABLE}, retryable=true</li>
     * </ul>
     */
    void sendPasswordSetupEmail(UUID keycloakUserId, String clientId, String redirectUri,
            int lifespanSeconds);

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
