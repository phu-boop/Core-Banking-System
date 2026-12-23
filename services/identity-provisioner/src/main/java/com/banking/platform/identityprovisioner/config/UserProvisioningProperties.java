package com.banking.platform.identityprovisioner.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration for the general user provisioning workflow.
 * Unlike ProvisionerRetailSeedProperties, this is NOT restricted to local environments.
 */
@ConfigurationProperties(prefix = "provisioner.user-provisioning")
public record UserProvisioningProperties(
        boolean keycloakAdminEnabled,
        String realm,
        String keycloakAdminUrl,
        String keycloakAdminClientId,
        String keycloakAdminClientSecret,
        boolean partyClientEnabled,
        String partyServiceUrl,
        String partyClientId,
        String partyClientSecret,
        boolean branchValidationEnabled,
        String branchServiceUrl,
        String branchClientId,
        String branchClientSecret) {

    public UserProvisioningProperties {
        if (keycloakAdminEnabled) {
            requireText(realm, "PROVISIONER_UP_REALM");
            requireText(keycloakAdminUrl, "PROVISIONER_UP_KEYCLOAK_ADMIN_URL");
            requireText(keycloakAdminClientId, "PROVISIONER_UP_ADMIN_CLIENT_ID");
            requireSecret(keycloakAdminClientSecret, "PROVISIONER_UP_ADMIN_CLIENT_SECRET");
        }
        if (partyClientEnabled) {
            requireText(partyServiceUrl, "PROVISIONER_UP_PARTY_SERVICE_URL");
            requireText(partyClientId, "PROVISIONER_UP_PARTY_CLIENT_ID");
            requireSecret(partyClientSecret, "PROVISIONER_UP_PARTY_CLIENT_SECRET");
        }
        if (branchValidationEnabled) {
            requireText(branchServiceUrl, "PROVISIONER_UP_BRANCH_SERVICE_URL");
            requireText(branchClientId, "PROVISIONER_UP_BRANCH_CLIENT_ID");
            requireSecret(branchClientSecret, "PROVISIONER_UP_BRANCH_CLIENT_SECRET");
        }
    }

    public String tokenUri(String issuerUri) {
        return issuerUri.replaceAll("/+$", "") + "/protocol/openid-connect/token";
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    "Required property " + name + " is missing for user-provisioning");
        }
    }

    private static void requireSecret(String value, String name) {
        if (value == null || value.length() < 8) {
            throw new IllegalStateException(
                    "PROVISIONER_UP_* secret " + name + " must be set when enabled");
        }
    }

    @Override
    public String toString() {
        return "UserProvisioningProperties[keycloakAdminEnabled=" + keycloakAdminEnabled
                + ", partyClientEnabled=" + partyClientEnabled
                + ", branchValidationEnabled=" + branchValidationEnabled
                + ", realm=" + realm
                + ", urls=<configured>, clients=<configured>, secrets=<redacted>]";
    }
}
