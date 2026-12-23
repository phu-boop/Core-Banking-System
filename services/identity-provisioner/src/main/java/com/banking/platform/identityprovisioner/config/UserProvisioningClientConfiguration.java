package com.banking.platform.identityprovisioner.config;

import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.InMemoryOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.web.client.RestClient;

/**
 * OAuth2 client-credentials beans for the user-provisioning integrations.
 *
 * <p>Client registrations are kept local to each manager instead of being exposed as
 * Spring beans, so this configuration never collides with
 * {@link RetailSeedClientConfiguration} when both flows are enabled.
 */
@Configuration
public class UserProvisioningClientConfiguration {

    @Bean
    @Qualifier("userProvisioningKeycloakAuthorizedClientManager")
    @ConditionalOnProperty(
            prefix = "provisioner.user-provisioning",
            name = "keycloak-admin-enabled",
            havingValue = "true")
    OAuth2AuthorizedClientManager userProvisioningKeycloakAuthorizedClientManager(
            UserProvisioningProperties properties, ProvisionerSecurityProperties securityProperties) {
        return clientCredentialsManager(
                "user-provisioning-keycloak-admin",
                properties.keycloakAdminClientId(),
                properties.keycloakAdminClientSecret(),
                properties.tokenUri(securityProperties.issuerUri()));
    }

    @Bean
    @Qualifier("userProvisioningKeycloakRestClient")
    @ConditionalOnProperty(
            prefix = "provisioner.user-provisioning",
            name = "keycloak-admin-enabled",
            havingValue = "true")
    RestClient userProvisioningKeycloakRestClient(
            RestClient.Builder builder, UserProvisioningProperties properties) {
        return builder.baseUrl(properties.keycloakAdminUrl()).build();
    }

    @Bean
    @Qualifier("userProvisioningPartyAuthorizedClientManager")
    @ConditionalOnProperty(
            prefix = "provisioner.user-provisioning",
            name = "party-client-enabled",
            havingValue = "true")
    OAuth2AuthorizedClientManager userProvisioningPartyAuthorizedClientManager(
            UserProvisioningProperties properties, ProvisionerSecurityProperties securityProperties) {
        return clientCredentialsManager(
                "user-provisioning-party",
                properties.partyClientId(),
                properties.partyClientSecret(),
                properties.tokenUri(securityProperties.issuerUri()));
    }

    @Bean
    @Qualifier("userProvisioningPartyRestClient")
    @ConditionalOnProperty(
            prefix = "provisioner.user-provisioning",
            name = "party-client-enabled",
            havingValue = "true")
    RestClient userProvisioningPartyRestClient(
            RestClient.Builder builder, UserProvisioningProperties properties) {
        return builder.baseUrl(properties.partyServiceUrl()).build();
    }

    @Bean
    @Qualifier("userProvisioningBranchAuthorizedClientManager")
    @ConditionalOnProperty(
            prefix = "provisioner.user-provisioning",
            name = "branch-validation-enabled",
            havingValue = "true")
    OAuth2AuthorizedClientManager userProvisioningBranchAuthorizedClientManager(
            UserProvisioningProperties properties, ProvisionerSecurityProperties securityProperties) {
        return clientCredentialsManager(
                "user-provisioning-branch",
                properties.branchClientId(),
                properties.branchClientSecret(),
                properties.tokenUri(securityProperties.issuerUri()));
    }

    @Bean
    @Qualifier("userProvisioningBranchRestClient")
    @ConditionalOnProperty(
            prefix = "provisioner.user-provisioning",
            name = "branch-validation-enabled",
            havingValue = "true")
    RestClient userProvisioningBranchRestClient(
            RestClient.Builder builder, UserProvisioningProperties properties) {
        return builder.baseUrl(properties.branchServiceUrl()).build();
    }

    private static OAuth2AuthorizedClientManager clientCredentialsManager(
            String registrationId, String clientId, String clientSecret, String tokenUri) {
        ClientRegistration registration = ClientRegistration
                .withRegistrationId(registrationId)
                .clientId(clientId)
                .clientSecret(clientSecret)
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .tokenUri(tokenUri)
                .build();
        ClientRegistrationRepository repository =
                new InMemoryClientRegistrationRepository(List.of(registration));
        OAuth2AuthorizedClientService authorizedClientService =
                new InMemoryOAuth2AuthorizedClientService(repository);
        var manager = new AuthorizedClientServiceOAuth2AuthorizedClientManager(
                repository, authorizedClientService);
        manager.setAuthorizedClientProvider(
                OAuth2AuthorizedClientProviderBuilder.builder().clientCredentials().build());
        return manager;
    }
}
