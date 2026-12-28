package com.banking.platform.identityprovisioner.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.banking.platform.identityprovisioner.integration.OidcAccountSeedClient;
import com.banking.platform.identityprovisioner.integration.OidcKeycloakAdminClient;
import com.banking.platform.identityprovisioner.integration.OidcPartySeedClient;
import com.banking.platform.identityprovisioner.integration.OidcUserProvisioningBranchClient;
import com.banking.platform.identityprovisioner.integration.OidcUserProvisioningKeycloakClient;
import com.banking.platform.identityprovisioner.integration.OidcUserProvisioningPartyClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;

/**
 * Boots both OAuth2 client configurations at the same time with every consumer
 * registered, proving the retail-seed and user-provisioning flows each receive
 * their own {@link OAuth2AuthorizedClientManager} without ambiguous injection.
 */
class AuthorizedClientManagerWiringTests {

    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner()
                    .withPropertyValues(
                            "provisioner.security.issuer-uri=http://localhost:8180/realms/core-banking",
                            "provisioner.security.jwk-set-uri=http://localhost:8180/realms/core-banking/certs",
                            "provisioner.security.audience=identity-provisioner",
                            "provisioner.security.cli-client-id=identity-provisioner-cli",
                            "provisioner.security.allow-http=true",
                            "provisioner.retail-seed.enabled=true",
                            "provisioner.retail-seed.target-environment=local",
                            "provisioner.retail-seed.realm=core-banking",
                            "provisioner.retail-seed.issuer-uri=http://localhost:8180/realms/core-banking",
                            "provisioner.retail-seed.party-service-url=http://localhost:8081",
                            "provisioner.retail-seed.account-service-url=http://localhost:8085",
                            "provisioner.retail-seed.keycloak-admin-url=http://localhost:8180",
                            "provisioner.retail-seed.temporary-password=local-seed-password-123",
                            "provisioner.retail-seed.party-client-id=party-seeder",
                            "provisioner.retail-seed.party-client-secret=party-seeder-secret-123",
                            "provisioner.retail-seed.account-client-id=account-seeder",
                            "provisioner.retail-seed.account-client-secret=account-seeder-secret-123",
                            "provisioner.retail-seed.keycloak-admin-client-id=keycloak-seeder",
                            "provisioner.retail-seed.keycloak-admin-client-secret=keycloak-seeder-secret-123",
                            "provisioner.user-provisioning.keycloak-admin-enabled=true",
                            "provisioner.user-provisioning.realm=core-banking",
                            "provisioner.user-provisioning.keycloak-admin-url=http://localhost:8180",
                            "provisioner.user-provisioning.keycloak-admin-client-id=up-keycloak-admin",
                            "provisioner.user-provisioning.keycloak-admin-client-secret=up-keycloak-admin-secret-123",
                            "provisioner.user-provisioning.party-client-enabled=true",
                            "provisioner.user-provisioning.party-service-url=http://localhost:8081",
                            "provisioner.user-provisioning.party-client-id=up-party",
                            "provisioner.user-provisioning.party-client-secret=up-party-secret-123",
                            "provisioner.user-provisioning.branch-validation-enabled=true",
                            "provisioner.user-provisioning.branch-service-url=http://localhost:8082",
                            "provisioner.user-provisioning.branch-client-id=up-branch",
                            "provisioner.user-provisioning.branch-client-secret=up-branch-secret-123")
                    .withUserConfiguration(
                            PropertiesConfiguration.class,
                            SupportConfiguration.class,
                            RetailSeedClientConfiguration.class,
                            UserProvisioningClientConfiguration.class)
                    .withBean(OidcPartySeedClient.class)
                    .withBean(OidcAccountSeedClient.class)
                    .withBean(OidcKeycloakAdminClient.class)
                    .withBean(OidcUserProvisioningKeycloakClient.class)
                    .withBean(OidcUserProvisioningPartyClient.class)
                    .withBean(OidcUserProvisioningBranchClient.class);

    @Test
    void wiresEachConsumerToItsIntendedAuthorizedClientManager() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();

            // Four manager beans coexist: one retail-seed manager plus one per
            // user-provisioning integration, which is exactly the ambiguity that
            // used to break startup before explicit qualifiers.
            assertThat(context.getBeansOfType(OAuth2AuthorizedClientManager.class))
                    .containsOnlyKeys(
                            "retailSeedAuthorizedClientManager",
                            "userProvisioningKeycloakAuthorizedClientManager",
                            "userProvisioningPartyAuthorizedClientManager",
                            "userProvisioningBranchAuthorizedClientManager");

            assertThat(managerOf(context.getBean(OidcPartySeedClient.class)))
                    .isSameAs(context.getBean("retailSeedAuthorizedClientManager"));
            assertThat(managerOf(context.getBean(OidcAccountSeedClient.class)))
                    .isSameAs(context.getBean("retailSeedAuthorizedClientManager"));
            assertThat(managerOf(context.getBean(OidcKeycloakAdminClient.class)))
                    .isSameAs(context.getBean("retailSeedAuthorizedClientManager"));
            assertThat(managerOf(context.getBean(OidcUserProvisioningKeycloakClient.class)))
                    .isSameAs(context.getBean("userProvisioningKeycloakAuthorizedClientManager"));
            assertThat(managerOf(context.getBean(OidcUserProvisioningPartyClient.class)))
                    .isSameAs(context.getBean("userProvisioningPartyAuthorizedClientManager"));
            assertThat(managerOf(context.getBean(OidcUserProvisioningBranchClient.class)))
                    .isSameAs(context.getBean("userProvisioningBranchAuthorizedClientManager"));
        });
    }

    private static Object managerOf(Object consumer) {
        return ReflectionTestUtils.getField(consumer, "authorizedClientManager");
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties({
        ProvisionerRetailSeedProperties.class,
        ProvisionerSecurityProperties.class,
        UserProvisioningProperties.class
    })
    static class PropertiesConfiguration {}

    @Configuration(proxyBeanMethods = false)
    static class SupportConfiguration {
        @Bean
        RestClient.Builder restClientBuilder() {
            return RestClient.builder();
        }

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }
}
