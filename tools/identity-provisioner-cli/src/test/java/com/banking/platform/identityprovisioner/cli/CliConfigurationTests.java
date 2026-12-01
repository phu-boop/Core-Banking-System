package com.banking.platform.identityprovisioner.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import org.junit.jupiter.api.Test;

class CliConfigurationTests {
    @Test
    void buildsKeycloakAndProvisionerEndpointsFromConfiguredBaseUrls() {
        CliConfiguration configuration = new CliConfiguration(
                URI.create("https://idp.example/realms/core-banking/"),
                URI.create("https://provisioner.example/"),
                "identity-provisioner-cli");

        assertThat(configuration.deviceAuthorizationEndpoint()).hasToString(
                "https://idp.example/realms/core-banking/protocol/openid-connect/auth/device");
        assertThat(configuration.tokenEndpoint()).hasToString(
                "https://idp.example/realms/core-banking/protocol/openid-connect/token");
        assertThat(configuration.provisioningEndpoint("/requests"))
                .hasToString("https://provisioner.example/internal/v1/provisioning/requests");
        assertThat(configuration.internalEndpoint("/internal/v1/retail-seeds/prepare"))
                .hasToString("https://provisioner.example/internal/v1/retail-seeds/prepare");
    }

    @Test
    void permitsHttpOnlyForLoopbackDevelopmentUrls() {
        assertThat(new CliConfiguration(
                URI.create("http://localhost:8180/realms/core-banking"),
                URI.create("http://127.0.0.1:8084"),
                "identity-provisioner-cli").apiBaseUri())
                .hasToString("http://127.0.0.1:8084");
        assertThatThrownBy(() -> new CliConfiguration(
                URI.create("http://idp.example/realms/core-banking"),
                URI.create("https://provisioner.example"),
                "identity-provisioner-cli"))
                .isInstanceOf(ProvisionerCliException.class)
                .hasMessageContaining("must use HTTPS");
    }

    @Test
    void rejectsClientIdsContainingWhitespace() {
        assertThatThrownBy(() -> new CliConfiguration(
                URI.create("https://idp.example/realms/core-banking"),
                URI.create("https://provisioner.example"),
                "identity provisioner cli"))
                .isInstanceOf(ProvisionerCliException.class)
                .hasMessageContaining("contain no whitespace");
    }
}
