package com.banking.platform.identityprovisioner.config;

import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.InMemoryOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.web.client.RestClient;

@Configuration
@ConditionalOnProperty(prefix = "provisioner.retail-seed", name = "enabled", havingValue = "true")
public class RetailSeedClientConfiguration {
    @Bean
    @Qualifier("retailSeedClientRegistrations")
    ClientRegistrationRepository retailSeedClientRegistrations(
            ProvisionerRetailSeedProperties properties) {
        return new InMemoryClientRegistrationRepository(List.of(
                registration("seed-party", properties.partyClientId(),
                        properties.partyClientSecret(), properties.tokenUri()),
                registration("seed-account", properties.accountClientId(),
                        properties.accountClientSecret(), properties.tokenUri()),
                registration("seed-keycloak-admin", properties.keycloakAdminClientId(),
                        properties.keycloakAdminClientSecret(), properties.tokenUri())));
    }

    @Bean
    @Qualifier("retailSeedAuthorizedClientService")
    OAuth2AuthorizedClientService retailSeedAuthorizedClientService(
            @Qualifier("retailSeedClientRegistrations")
            ClientRegistrationRepository retailSeedClientRegistrations) {
        return new InMemoryOAuth2AuthorizedClientService(retailSeedClientRegistrations);
    }

    @Bean
    @Qualifier("retailSeedAuthorizedClientManager")
    OAuth2AuthorizedClientManager retailSeedAuthorizedClientManager(
            @Qualifier("retailSeedClientRegistrations")
            ClientRegistrationRepository retailSeedClientRegistrations,
            @Qualifier("retailSeedAuthorizedClientService")
            OAuth2AuthorizedClientService retailSeedAuthorizedClientService) {
        var manager = new AuthorizedClientServiceOAuth2AuthorizedClientManager(
                retailSeedClientRegistrations, retailSeedAuthorizedClientService);
        manager.setAuthorizedClientProvider(
                OAuth2AuthorizedClientProviderBuilder.builder().clientCredentials().build());
        return manager;
    }

    @Bean
    @Qualifier("retailSeedPartyRestClient")
    RestClient retailSeedPartyRestClient(
            RestClient.Builder builder, ProvisionerRetailSeedProperties properties) {
        return builder.baseUrl(properties.partyServiceUrl()).build();
    }

    @Bean
    @Qualifier("retailSeedAccountRestClient")
    RestClient retailSeedAccountRestClient(
            RestClient.Builder builder, ProvisionerRetailSeedProperties properties) {
        return builder.baseUrl(properties.accountServiceUrl()).build();
    }

    @Bean
    @Qualifier("retailSeedKeycloakRestClient")
    RestClient retailSeedKeycloakRestClient(
            RestClient.Builder builder, ProvisionerRetailSeedProperties properties) {
        return builder.baseUrl(properties.keycloakAdminUrl()).build();
    }

    private static ClientRegistration registration(
            String registrationId, String clientId, String clientSecret, String tokenUri) {
        return ClientRegistration.withRegistrationId(registrationId)
                .clientId(clientId)
                .clientSecret(clientSecret)
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .tokenUri(tokenUri)
                .build();
    }
}
