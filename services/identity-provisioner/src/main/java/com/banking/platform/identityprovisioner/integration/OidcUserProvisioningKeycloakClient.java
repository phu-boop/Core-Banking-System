package com.banking.platform.identityprovisioner.integration;

import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningKeycloakClient;
import com.banking.platform.identityprovisioner.config.UserProvisioningProperties;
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
@ConditionalOnProperty(
        prefix = "provisioner.user-provisioning",
        name = "keycloak-admin-enabled",
        havingValue = "true",
        matchIfMissing = false)
public class OidcUserProvisioningKeycloakClient implements UserProvisioningKeycloakClient {

    private final OAuth2AuthorizedClientManager authorizedClientManager;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final UserProvisioningProperties properties;

    public OidcUserProvisioningKeycloakClient(
            @Qualifier("userProvisioningKeycloakAuthorizedClientManager")
            OAuth2AuthorizedClientManager authorizedClientManager,
            @Qualifier("userProvisioningKeycloakRestClient") RestClient restClient,
            ObjectMapper objectMapper,
            UserProvisioningProperties properties) {
        this.authorizedClientManager = authorizedClientManager;
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    @Override
    public UUID createDisabledUser(CreateKeycloakUserRequest request) {
        ObjectNode user = objectMapper.createObjectNode();
        user.put("username", request.username());
        user.put("email", request.email());
        user.put("enabled", false);
        user.put("emailVerified", false);
        if (request.firstName() != null) user.put("firstName", request.firstName());
        if (request.lastName() != null) user.put("lastName", request.lastName());
        ArrayNode actions = user.putArray("requiredActions");
        actions.add("UPDATE_PASSWORD");
        ObjectNode attributes = user.putObject("attributes");
        attributes.putArray("partyId").add(request.partyId().toString());
        attributes.putArray("provisioningRequestId").add(request.provisioningRequestId().toString());

        try {
            restClient.post()
                    .uri("/admin/realms/{realm}/users", properties.realm())
                    .headers(h -> h.setBearerAuth(accessToken()))
                    .body(user)
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException ex) {
            if (ex.getStatusCode().value() == HttpStatus.CONFLICT.value()) {
                throw new ProvisioningKeycloakException(
                        "KEYCLOAK_USERNAME_CONFLICT", true,
                        "A Keycloak user with this username or email already exists", ex);
            }
            throw new ProvisioningKeycloakException(
                    "KEYCLOAK_USER_CREATE_REJECTED", false,
                    "Keycloak rejected user creation: " + ex.getMessage(), ex);
        } catch (RestClientException ex) {
            throw new ProvisioningKeycloakException(
                    "KEYCLOAK_ADMIN_UNAVAILABLE", false,
                    "Keycloak admin API is unavailable", ex);
        }

        // Fetch the created user's ID by exact username lookup
        List<JsonNode> users = findByExactUsername(request.username());
        if (users.isEmpty()) {
            throw new ProvisioningKeycloakException(
                    "KEYCLOAK_USER_NOT_FOUND_AFTER_CREATE", false,
                    "Keycloak user was not found after creation");
        }
        return UUID.fromString(users.get(0).path("id").asText());
    }

    @Override
    public KeycloakUserInfo inspectUser(UUID keycloakUserId) {
        JsonNode user = getUser(keycloakUserId);
        return mapUser(user);
    }

    @Override
    public void enableUser(UUID keycloakUserId) {
        JsonNode user = getUser(keycloakUserId);
        KeycloakUserInfo info = mapUser(user);
        if (!info.passwordUpdateRequired()) {
            throw new ProvisioningKeycloakException(
                    "KEYCLOAK_UPDATE_PASSWORD_MISSING", true,
                    "Keycloak user must retain the UPDATE_PASSWORD required action before enabling");
        }
        if (info.enabled()) {
            return; // already enabled — idempotent
        }
        ObjectNode updated = user.deepCopy();
        updated.put("enabled", true);
        try {
            restClient.put()
                    .uri("/admin/realms/{realm}/users/{id}", properties.realm(), keycloakUserId)
                    .headers(h -> h.setBearerAuth(accessToken()))
                    .body(updated)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException ex) {
            throw new ProvisioningKeycloakException(
                    "KEYCLOAK_USER_ENABLE_FAILED", false,
                    "Failed to enable Keycloak user", ex);
        }
    }

    // ---- private helpers ----

    private JsonNode getUser(UUID userId) {
        try {
            JsonNode user = restClient.get()
                    .uri("/admin/realms/{realm}/users/{id}", properties.realm(), userId)
                    .headers(h -> h.setBearerAuth(accessToken()))
                    .retrieve()
                    .body(JsonNode.class);
            if (user == null) {
                throw new ProvisioningKeycloakException(
                        "KEYCLOAK_USER_NOT_FOUND", true, "Keycloak user not found: " + userId);
            }
            return user;
        } catch (HttpClientErrorException ex) {
            if (ex.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                throw new ProvisioningKeycloakException(
                        "KEYCLOAK_USER_NOT_FOUND", true,
                        "Keycloak user not found: " + userId, ex);
            }
            throw new ProvisioningKeycloakException(
                    "KEYCLOAK_ADMIN_REJECTED", false,
                    "Keycloak admin API rejected the request", ex);
        } catch (RestClientException ex) {
            throw new ProvisioningKeycloakException(
                    "KEYCLOAK_ADMIN_UNAVAILABLE", false,
                    "Keycloak admin API is unavailable", ex);
        }
    }

    private List<JsonNode> findByExactUsername(String username) {
        try {
            List<JsonNode> users = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/admin/realms/{realm}/users")
                            .queryParam("username", username)
                            .queryParam("exact", true)
                            .build(properties.realm()))
                    .headers(h -> h.setBearerAuth(accessToken()))
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            return users == null ? List.of() : users;
        } catch (RestClientException ex) {
            throw new ProvisioningKeycloakException(
                    "KEYCLOAK_ADMIN_UNAVAILABLE", false,
                    "Keycloak admin API is unavailable", ex);
        }
    }

    private KeycloakUserInfo mapUser(JsonNode user) {
        UUID keycloakUserId;
        try {
            keycloakUserId = UUID.fromString(user.path("id").asText());
        } catch (IllegalArgumentException ex) {
            throw new ProvisioningKeycloakException(
                    "KEYCLOAK_USER_INVALID", true, "Keycloak user has an invalid ID", ex);
        }
        boolean enabled = user.path("enabled").asBoolean();
        boolean passwordUpdateRequired = false;
        for (JsonNode action : user.path("requiredActions")) {
            if ("UPDATE_PASSWORD".equals(action.asText())) {
                passwordUpdateRequired = true;
                break;
            }
        }
        UUID partyId = nullableUuid(user.path("attributes").path("partyId").path(0).asText(null));
        UUID provisioningRequestId = nullableUuid(
                user.path("attributes").path("provisioningRequestId").path(0).asText(null));
        return new KeycloakUserInfo(
                keycloakUserId,
                user.path("username").asText(null),
                user.path("email").asText(null),
                enabled,
                passwordUpdateRequired,
                partyId,
                provisioningRequestId);
    }

    private UUID nullableUuid(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private String accessToken() {
        try {
            var client = authorizedClientManager.authorize(
                    OAuth2AuthorizeRequest
                            .withClientRegistrationId("user-provisioning-keycloak-admin")
                            .principal("identity-provisioner-user-provisioning")
                            .build());
            if (client == null || client.getAccessToken() == null) {
                throw new ProvisioningKeycloakException(
                        "KEYCLOAK_CLIENT_CREDENTIALS_UNAVAILABLE", false,
                        "Cannot obtain Keycloak admin access token");
            }
            return client.getAccessToken().getTokenValue();
        } catch (OAuth2AuthorizationException ex) {
            throw new ProvisioningKeycloakException(
                    "KEYCLOAK_CLIENT_CREDENTIALS_UNAVAILABLE", false,
                    "OAuth2 authorization for Keycloak admin failed", ex);
        }
    }
}
