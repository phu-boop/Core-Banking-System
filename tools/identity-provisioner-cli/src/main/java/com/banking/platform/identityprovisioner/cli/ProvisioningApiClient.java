package com.banking.platform.identityprovisioner.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.Base64;

final class ProvisioningApiClient {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final CliConfiguration configuration;
    private final String accessToken;
    private final HttpClient httpClient;

    ProvisioningApiClient(CliConfiguration configuration, String accessToken) {
        this(configuration, accessToken,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    }
    

    ProvisioningApiClient(
            CliConfiguration configuration, String accessToken, HttpClient httpClient) {
        this.configuration = configuration;
        this.accessToken = accessToken;
        this.httpClient = httpClient;
        logTokenClaimsIfEnabled();
    }
    private void logTokenClaimsIfEnabled() {
        if (!Boolean.getBoolean("identity.provisioner.cli.debug-token-claims")) {
            return;
        }

        String[] parts = accessToken.split("\\.", -1);
        if (parts.length != 3) {
            System.err.println("JWT diagnostic: token is not a three-part JWT; token hidden.");
            return;
        }

        try {
            JsonNode claims = OBJECT_MAPPER.readTree(
                    Base64.getUrlDecoder().decode(parts[1]));
            JsonNode audience = claims.path("aud");
            JsonNode roles = claims.path("resource_access")
                    .path(configuration.clientId())
                    .path("roles");

            System.err.println("JWT diagnostic (claims are unverified; token hidden).");
            System.err.println("  iss: " + claims.path("iss").asText("<missing>"));
            System.err.println("  aud: " + (audience.isMissingNode() ? "<missing>" : audience));
            System.err.println("  azp: " + claims.path("azp").asText("<missing>"));
            System.err.println("  exp: " + claims.path("exp").asText("<missing>"));
            System.err.println("  CLI roles: " + (roles.isMissingNode() ? "<missing>" : roles));
        } catch (IOException | IllegalArgumentException exception) {
            System.err.println("JWT diagnostic: could not decode claims; token hidden.");
        }
    }

    String dryRun(String requestJson) {
        return send("POST", "/dry-runs", requestJson, null);
    }

    String submit(String requestJson, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ProvisionerCliException("Idempotency key must not be blank");
        }
        return send("POST", "/requests", requestJson, idempotencyKey);
    }

    String get(UUID requestId) {
        return send("GET", "/requests/" + requestId, null, null);
    }

    String approve(UUID requestId, String payloadHash) {
        return send("POST", "/requests/" + requestId + "/approve",
                hashJson(payloadHash), null);
    }

    String apply(UUID requestId, String payloadHash) {
        return send("POST", "/requests/" + requestId + "/apply",
                hashJson(payloadHash), null);
    }

    String prepareRetailSeed(String reason, String ticketReference, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()
                || idempotencyKey.trim().length() > 128) {
            throw new ProvisionerCliException(
                    "Idempotency key must be non-empty and at most 128 characters");
        }
        try {
            String body = OBJECT_MAPPER.writeValueAsString(OBJECT_MAPPER.createObjectNode()
                    .put("reason", reason)
                    .put("ticketReference", ticketReference));
            return sendInternal("POST", "/internal/v1/retail-seeds/prepare", body, idempotencyKey);
        } catch (IOException exception) {
            throw new ProvisionerCliException("Could not serialize the Retail seed request", exception);
        }
    }

    String getRetailSeed(UUID runId) {
        return sendInternal("GET", "/internal/v1/retail-seeds/" + runId, null, null);
    }

    String completeRetailSeed(UUID runId) {
        return sendInternal(
                "POST", "/internal/v1/retail-seeds/" + runId + "/complete", "{}", null);
    }

    String createSecondaryRetailSeedAccount(UUID runId) {
        return sendInternal(
                "POST", "/internal/v1/retail-seeds/" + runId + "/secondary-account", "{}", null);
    }

    private String send(String method, String path, String body, String idempotencyKey) {
        return sendInternal(method, "/internal/v1/provisioning" + path, body, idempotencyKey);
    }

    private String sendInternal(String method, String path, String body, String idempotencyKey) {
        URI uri = configuration.internalEndpoint(path);
        HttpRequest.Builder request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .header("Authorization", "Bearer " + accessToken);
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        if (body == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body));
        }

        HttpResponse<String> response;
        try {
            response = httpClient.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException exception) {
            throw new ProvisionerCliException("Could not reach the Identity Provisioner API", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ProvisionerCliException("Identity Provisioner request was interrupted", exception);
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw apiFailure(response.statusCode(), response.body());
        }
        return prettyJson(response.body());
    }

    private static String hashJson(String payloadHash) {
        if (payloadHash == null || !payloadHash.matches("[0-9a-f]{64}")) {
            throw new ProvisionerCliException("Payload hash must be 64 lowercase hexadecimal characters");
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(
                    OBJECT_MAPPER.createObjectNode().put("payloadHash", payloadHash));
        } catch (IOException exception) {
            throw new ProvisionerCliException("Could not serialize the payload hash", exception);
        }
    }

    private static ProvisionerCliException apiFailure(int status, String body) {
        try {
            JsonNode error = OBJECT_MAPPER.readTree(body);
            String code = error.path("code").asText();
            String message = error.path("message").asText();
            if (!code.isBlank() && !message.isBlank()) {
                return new ProvisionerCliException(
                        "Provisioning API returned HTTP " + status + " [" + code + "]: " + message);
            }
        } catch (IOException ignored) {
            return new ProvisionerCliException("Provisioning API returned HTTP " + status);
        }
        return new ProvisionerCliException("Provisioning API returned HTTP " + status);
    }

    private static String prettyJson(String body) {
        try {
            return OBJECT_MAPPER.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(OBJECT_MAPPER.readTree(body));
        } catch (IOException exception) {
            throw new ProvisionerCliException(
                    "Provisioning API returned an invalid JSON response", exception);
        }
    }
}
