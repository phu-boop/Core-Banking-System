package com.banking.platform.identityprovisioner.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ProvisioningApiClientTests {
    private HttpServer server;
    private URI baseUri;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(
                new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.start();
        baseUri = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void submitsWithBearerAndIdempotencyHeadersAndFormatsTheResponse() {
        AtomicReference<String> authorization = new AtomicReference<>();
        AtomicReference<String> idempotencyKey = new AtomicReference<>();
        AtomicReference<String> requestBody = new AtomicReference<>();
        server.createContext("/internal/v1/provisioning/requests", exchange -> {
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            idempotencyKey.set(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            respond(exchange, 201, """
                    {"requestId":"c735ac0d-51b9-4cec-9f62-2cab034ddfbb","status":"PENDING_APPROVAL"}
                    """);
        });
        ProvisioningApiClient client = apiClient("secret-access-token");

        String response = client.submit("{\"action\":\"ASSIGN_ROLE\"}", "CHG-4001");

        assertThat(authorization.get()).isEqualTo("Bearer secret-access-token");
        assertThat(idempotencyKey.get()).isEqualTo("CHG-4001");
        assertThat(requestBody.get()).contains("\"ASSIGN_ROLE\"");
        assertThat(response).contains("\"status\" : \"PENDING_APPROVAL\"");
        assertThat(response).doesNotContain("secret-access-token");
    }

    @Test
    void surfacesStructuredProvisioningErrorsWithoutEchoingTheBearerToken() {
        server.createContext("/internal/v1/provisioning/dry-runs", exchange ->
                respond(exchange, 422, """
                        {"code":"ROLE_VERSION_NOT_ASSIGNABLE","message":"Role Version is inactive"}
                        """));

        assertThatThrownBy(() -> apiClient("secret-access-token").dryRun("{}"))
                .isInstanceOf(ProvisionerCliException.class)
                .hasMessageContaining("ROLE_VERSION_NOT_ASSIGNABLE")
                .hasMessageContaining("Role Version is inactive")
                .hasMessageNotContaining("secret-access-token");
    }

    @Test
    void rejectsMalformedPayloadHashesBeforeSending() {
        ProvisioningApiClient client = apiClient("secret-access-token");

        assertThatThrownBy(() -> client.approve(UUID.randomUUID(), "invalid"))
                .isInstanceOf(ProvisionerCliException.class)
                .hasMessageContaining("64 lowercase hexadecimal");
    }

    @Test
    void debugTokenDiagnosticsNeverPrintTheAccessToken() {
        String accessToken = "header."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(
                        "{\"iss\":\"https://issuer.example\",\"aud\":\"identity-provisioner\"}"
                                .getBytes(StandardCharsets.UTF_8))
                + ".signature";
        String originalProperty =
                System.getProperty("identity.provisioner.cli.debug-token-claims");
        PrintStream originalError = System.err;
        ByteArrayOutputStream errorOutput = new ByteArrayOutputStream();
        try {
            System.setProperty("identity.provisioner.cli.debug-token-claims", "true");
            System.setErr(new PrintStream(errorOutput, true, StandardCharsets.UTF_8));
            apiClient(accessToken);
        } finally {
            System.setErr(originalError);
            if (originalProperty == null) {
                System.clearProperty("identity.provisioner.cli.debug-token-claims");
            } else {
                System.setProperty("identity.provisioner.cli.debug-token-claims", originalProperty);
            }
        }

        assertThat(errorOutput.toString(StandardCharsets.UTF_8))
                .contains("JWT diagnostic")
                .doesNotContain(accessToken);
    }

    @Test
    void submitsRetailSeedPrepareToTheDedicatedEndpointWithoutCredentials() {
        AtomicReference<String> requestPath = new AtomicReference<>();
        AtomicReference<String> idempotencyKey = new AtomicReference<>();
        AtomicReference<String> body = new AtomicReference<>();
        server.createContext("/internal/v1/retail-seeds/prepare", exchange -> {
            requestPath.set(exchange.getRequestURI().getPath());
            idempotencyKey.set(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            respond(exchange, 201, "{\"runId\":\"c735ac0d-51b9-4cec-9f62-2cab034ddfbb\"}");
        });

        String response = apiClient("secret-access-token").prepareRetailSeed(
                "Local UI test", "LOCAL-TEST-1", "retail-seed-local-1");

        assertThat(requestPath.get()).isEqualTo("/internal/v1/retail-seeds/prepare");
        assertThat(idempotencyKey.get()).isEqualTo("retail-seed-local-1");
        assertThat(body.get()).contains("\"reason\":\"Local UI test\"")
                .contains("\"ticketReference\":\"LOCAL-TEST-1\"")
                .doesNotContain("password");
        assertThat(response).contains("c735ac0d-51b9-4cec-9f62-2cab034ddfbb");
    }

    @Test
    void requestsTheFixedSecondaryAccountUsingTheCompletedSeedRunId() {
        UUID runId = UUID.fromString("c735ac0d-51b9-4cec-9f62-2cab034ddfbb");
        AtomicReference<String> requestPath = new AtomicReference<>();
        AtomicReference<String> requestBody = new AtomicReference<>();
        server.createContext("/internal/v1/retail-seeds/" + runId + "/secondary-account", exchange -> {
            requestPath.set(exchange.getRequestURI().getPath());
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            respond(exchange, 201, """
                    {"accountNumber":"DEMO-ACC-CUST-002","currency":"VND"}
                    """);
        });

        String response = apiClient("secret-access-token")
                .createSecondaryRetailSeedAccount(runId);

        assertThat(requestPath.get())
                .isEqualTo("/internal/v1/retail-seeds/" + runId + "/secondary-account");
        assertThat(requestBody.get()).isEqualTo("{}");
        assertThat(response).contains("DEMO-ACC-CUST-002").doesNotContain("secret-access-token");
    }

    private ProvisioningApiClient apiClient(String token) {
        CliConfiguration configuration = new CliConfiguration(
                URI.create("https://idp.example/realms/core-banking"), baseUri, "identity-provisioner-cli");
        return new ProvisioningApiClient(configuration, token, HttpClient.newHttpClient());
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] response = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, response.length);
        exchange.getResponseBody().write(response);
        exchange.close();
    }
}
