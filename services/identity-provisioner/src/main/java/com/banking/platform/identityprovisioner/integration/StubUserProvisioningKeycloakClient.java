package com.banking.platform.identityprovisioner.integration;

import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient.CreateKeycloakUserRequest;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient.KeycloakUserInfo;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient.ProvisioningKeycloakException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

/**
 * Stub {@link UserProvisioningKeycloakClient} active when the real OIDC client bean
 * is not registered (i.e., {@code provisioner.user-provisioning.keycloak-admin-enabled=false}).
 *
 * <p>All methods throw {@link ProvisioningKeycloakException} with code
 * {@code KEYCLOAK_CLIENT_NOT_CONFIGURED} and {@code conflict=false} (503-level).
 */
@Component
@ConditionalOnMissingBean(
        value = UserProvisioningKeycloakClient.class,
        ignored = StubUserProvisioningKeycloakClient.class)
public class StubUserProvisioningKeycloakClient implements UserProvisioningKeycloakClient {

    private static final Logger log =
            LoggerFactory.getLogger(StubUserProvisioningKeycloakClient.class);

    @Override
    public UUID createDisabledUser(CreateKeycloakUserRequest request) {
        log.warn("[USER-PROVISIONING] StubUserProvisioningKeycloakClient — Keycloak admin not configured");
        throw new ProvisioningKeycloakException(
                "KEYCLOAK_CLIENT_NOT_CONFIGURED", false,
                "User provisioning Keycloak admin is not configured. "
                        + "Set provisioner.user-provisioning.keycloak-admin-enabled=true.");
    }

    @Override
    public KeycloakUserInfo inspectUser(UUID keycloakUserId) {
        throw new ProvisioningKeycloakException(
                "KEYCLOAK_CLIENT_NOT_CONFIGURED", false,
                "User provisioning Keycloak admin is not configured.");
    }

    @Override
    public void enableUser(UUID keycloakUserId) {
        throw new ProvisioningKeycloakException(
                "KEYCLOAK_CLIENT_NOT_CONFIGURED", false,
                "User provisioning Keycloak admin is not configured.");
    }

    @Override
    public void sendPasswordSetupEmail(UUID keycloakUserId, String clientId,
            String redirectUri, int lifespanSeconds) {
        // Fail-open: local dev without real Keycloak SMTP — log and do not throw
        log.warn("[USER-PROVISIONING] StubUserProvisioningKeycloakClient — "
                + "password setup email not sent (stub): keycloakUserId={}", keycloakUserId);
    }
}
