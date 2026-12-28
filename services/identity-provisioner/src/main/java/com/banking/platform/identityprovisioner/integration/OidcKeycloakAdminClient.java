package com.banking.platform.identityprovisioner.integration;

import com.banking.platform.identityprovisioner.application.port.out.KeycloakAdminClient;
import com.banking.platform.identityprovisioner.config.ProvisionerRetailSeedProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
@ConditionalOnProperty(prefix = "provisioner.retail-seed", name = "enabled", havingValue = "true")
public class OidcKeycloakAdminClient implements KeycloakAdminClient {
    private static final String USERNAME = "demo-customer-01";
    private static final String EMAIL = "demo-customer-01@example.test";
    private static final String SEED_CODE = "DEMO-CUST-001";
    private final OAuth2AuthorizedClientManager authorizedClientManager;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final ProvisionerRetailSeedProperties properties;

    public OidcKeycloakAdminClient(
            @Qualifier("retailSeedAuthorizedClientManager")
            OAuth2AuthorizedClientManager authorizedClientManager,
            @Qualifier("retailSeedKeycloakRestClient") RestClient restClient,
            ObjectMapper objectMapper,
            ProvisionerRetailSeedProperties properties) {
        this.authorizedClientManager = authorizedClientManager;
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    @Override
    public KeycloakSeedUser ensureDisabledUser(UUID partyId) {
        JsonNode user = findByUsername().stream().findFirst().orElse(null);
        if (user == null) {
            createUser(partyId);
            user = findByUsername().stream().findFirst()
                    .orElseThrow(() -> new SeedIntegrationException(
                            "KEYCLOAK_USER_NOT_FOUND_AFTER_CREATE", false));
        }
        KeycloakSeedUser result = mapAndValidate(user, partyId);
        if (result.enabled()) {
            throw new SeedIntegrationException("KEYCLOAK_SEED_USER_ALREADY_ENABLED", true);
        }
        return result;
    }

    @Override
    public KeycloakSeedUser inspectUser(UUID keycloakUserId) {
        JsonNode user = getUser(keycloakUserId);
        return mapAndValidate(user, partyId(user));
    }

    @Override
    public void enableUser(UUID keycloakUserId) {
        JsonNode user = getUser(keycloakUserId);
        KeycloakSeedUser validated = mapAndValidate(user, partyId(user));
        if (!validated.passwordUpdateRequired()) {
            throw new SeedIntegrationException("KEYCLOAK_UPDATE_PASSWORD_ACTION_MISSING", true);
        }
        if (validated.enabled()) {
            return;
        }
        ObjectNode enabledUser = user.deepCopy();
        enabledUser.put("enabled", true);
        try {
            restClient.put()
                .uri("/admin/realms/{realm}/users/{id}", properties.realm(), keycloakUserId)
                .headers(headers -> headers.setBearerAuth(accessToken()))
                .body(enabledUser)
                .retrieve()
                .toBodilessEntity();
        } catch (RestClientException exception) {
            throw new SeedIntegrationException("KEYCLOAK_USER_ENABLE_FAILED", false, exception);
        }
    }

    private void createUser(UUID partyId) {
        ObjectNode user = objectMapper.createObjectNode();
        user.put("username", USERNAME);
        user.put("email", EMAIL);
        user.put("enabled", false);
        user.put("emailVerified", false);
        user.put("firstName", "Demo");
        user.put("lastName", "Customer 01");
        ArrayNode actions = user.putArray("requiredActions");
        actions.add("UPDATE_PASSWORD");
        ObjectNode attributes = user.putObject("attributes");
        attributes.putArray("seedCode").add(SEED_CODE);
        attributes.putArray("partyId").add(partyId.toString());
        ArrayNode credentials = user.putArray("credentials");
        ObjectNode password = credentials.addObject();
        password.put("type", "password");
        password.put("value", properties.temporaryPassword());
        password.put("temporary", true);
        try {
            restClient.post()
                    .uri("/admin/realms/{realm}/users", properties.realm())
                    .headers(headers -> headers.setBearerAuth(accessToken()))
                    .body(user)
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException exception) {
            if (exception.getStatusCode().value() != HttpStatus.CONFLICT.value()) {
                throw new SeedIntegrationException("KEYCLOAK_USER_CREATE_REJECTED", false, exception);
            }
        } catch (RestClientException exception) {
            throw new SeedIntegrationException("KEYCLOAK_ADMIN_UNAVAILABLE", false, exception);
        }
    }

    private List<JsonNode> findByUsername() {
        try {
            List<JsonNode> users = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/admin/realms/{realm}/users")
                            .queryParam("username", USERNAME)
                            .queryParam("exact", true)
                            .build(properties.realm()))
                    .headers(headers -> headers.setBearerAuth(accessToken()))
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            return users == null ? List.of() : users;
        } catch (RestClientException exception) {
            throw new SeedIntegrationException("KEYCLOAK_ADMIN_UNAVAILABLE", false, exception);
        }
    }

    private JsonNode getUser(UUID userId) {
        try {
            JsonNode user = restClient.get()
                    .uri("/admin/realms/{realm}/users/{id}", properties.realm(), userId)
                    .headers(headers -> headers.setBearerAuth(accessToken()))
                    .retrieve()
                    .body(JsonNode.class);
            if (user == null) {
                throw new SeedIntegrationException("KEYCLOAK_USER_NOT_FOUND", true);
            }
            return user;
        } catch (HttpClientErrorException exception) {
            boolean conflict = exception.getStatusCode().value() == HttpStatus.NOT_FOUND.value();
            throw new SeedIntegrationException(
                    conflict ? "KEYCLOAK_USER_NOT_FOUND" : "KEYCLOAK_ADMIN_REJECTED",
                    conflict, exception);
        } catch (RestClientException exception) {
            throw new SeedIntegrationException("KEYCLOAK_ADMIN_UNAVAILABLE", false, exception);
        }
    }

    private KeycloakSeedUser mapAndValidate(JsonNode user, UUID expectedPartyId) {
        UUID userId;
        UUID linkedParty;
        try {
            userId = UUID.fromString(user.path("id").asText());
            linkedParty = partyId(user);
        } catch (IllegalArgumentException exception) {
            throw new SeedIntegrationException("KEYCLOAK_SEED_USER_INVALID", true, exception);
        }
        String username = user.path("username").asText();
        String email = user.path("email").asText();
        String seedCode = user.path("attributes").path("seedCode").path(0).asText();
        boolean enabled = user.path("enabled").asBoolean();
        boolean updateRequired = false;
        JsonNode requiredActions = user.path("requiredActions");
        if (requiredActions.isArray()) {
            for (JsonNode action : requiredActions) {
                if ("UPDATE_PASSWORD".equals(action.asText())) {
                    updateRequired = true;
                }
            }
        }
        if (!USERNAME.equals(username) || !EMAIL.equals(email)
                || !SEED_CODE.equals(seedCode) || !expectedPartyId.equals(linkedParty)) {
            throw new SeedIntegrationException("KEYCLOAK_EXISTING_USER_MISMATCH", true);
        }
        return new KeycloakSeedUser(
                userId, username, email, enabled, updateRequired, linkedParty, seedCode);
    }

    private UUID partyId(JsonNode user) {
        try {
            return UUID.fromString(user.path("attributes").path("partyId").path(0).asText());
        } catch (IllegalArgumentException exception) {
            throw new SeedIntegrationException("KEYCLOAK_SEED_USER_INVALID", true, exception);
        }
    }

    private String accessToken() {
        try {
            var client = authorizedClientManager.authorize(
                    OAuth2AuthorizeRequest.withClientRegistrationId("seed-keycloak-admin")
                            .principal("identity-provisioner-retail-seed")
                            .build());
            if (client == null || client.getAccessToken() == null) {
                throw new SeedIntegrationException("KEYCLOAK_CLIENT_CREDENTIALS_UNAVAILABLE", false);
            }
            return client.getAccessToken().getTokenValue();
        } catch (OAuth2AuthorizationException exception) {
            throw new SeedIntegrationException("KEYCLOAK_CLIENT_CREDENTIALS_UNAVAILABLE", false, exception);
        }
    }
}
