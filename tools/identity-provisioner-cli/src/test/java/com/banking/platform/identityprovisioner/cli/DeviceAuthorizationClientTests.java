package com.banking.platform.identityprovisioner.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DeviceAuthorizationClientTests {
    private HttpServer server;
    private URI issuer;
    private URI apiBase;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(
                new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.start();
        int port = server.getAddress().getPort();
        issuer = URI.create("http://127.0.0.1:" + port + "/realms/core-banking");
        apiBase = URI.create("http://127.0.0.1:" + port);
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void obtainsTokenWithoutPrintingDeviceOrAccessToken() {
        AtomicReference<String> deviceRequest = new AtomicReference<>();
        AtomicReference<String> tokenRequest = new AtomicReference<>();
        server.createContext("/realms/core-banking/protocol/openid-connect/auth/device", exchange -> {
            deviceRequest.set(readBody(exchange));
            respond(exchange, 200, """
                    {"device_code":"device-secret-value","user_code":"ABCD-EFGH",
                     "verification_uri":"http://127.0.0.1:%d/activate",
                     "expires_in":60,"interval":1}
                    """.formatted(server.getAddress().getPort()));
        });
        server.createContext("/realms/core-banking/protocol/openid-connect/token", exchange -> {
            tokenRequest.set(readBody(exchange));
            respond(exchange, 200, """
                    {"access_token":"access-token-secret","token_type":"Bearer","expires_in":300}
                    """);
        });
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        DeviceAuthorizationClient client = new DeviceAuthorizationClient(
                configuration(),
                HttpClient.newHttpClient(),
                new PrintStream(output, true, StandardCharsets.UTF_8),
                duration -> {});

        assertThat(client.authorize()).isEqualTo("access-token-secret");
        assertThat(deviceRequest.get()).contains("client_id=identity-provisioner-cli", "scope=openid");
        assertThat(tokenRequest.get()).contains(
                "grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Adevice_code",
                "device_code=device-secret-value");
        assertThat(output.toString(StandardCharsets.UTF_8))
                .contains("ABCD-EFGH")
                .doesNotContain("device-secret-value", "access-token-secret");
    }

    @Test
    void pollsWhileAuthorizationIsPendingThenReturnsTheBearerToken() {
        AtomicInteger polls = new AtomicInteger();
        server.createContext("/realms/core-banking/protocol/openid-connect/auth/device", exchange ->
                respond(exchange, 200, """
                        {"device_code":"temporary-device-code","user_code":"WXYZ-1234",
                         "verification_uri":"https://idp.example/activate","expires_in":60,"interval":1}
                        """));
        server.createContext("/realms/core-banking/protocol/openid-connect/token", exchange -> {
            if (polls.incrementAndGet() == 1) {
                respond(exchange, 400, "{\"error\":\"authorization_pending\"}");
            } else {
                respond(exchange, 200, "{\"access_token\":\"accepted\",\"token_type\":\"Bearer\"}");
            }
        });
        DeviceAuthorizationClient client = new DeviceAuthorizationClient(
                configuration(), HttpClient.newHttpClient(), new PrintStream(new ByteArrayOutputStream()),
                duration -> {});

        assertThat(client.authorize()).isEqualTo("accepted");
        assertThat(polls).hasValue(2);
    }

    @Test
    void failsClearlyWhenTheOperatorDeniesTheDeviceRequest() {
        server.createContext("/realms/core-banking/protocol/openid-connect/auth/device", exchange ->
                respond(exchange, 200, """
                        {"device_code":"temporary-device-code","user_code":"WXYZ-1234",
                         "verification_uri":"https://idp.example/activate","expires_in":60,"interval":1}
                        """));
        server.createContext("/realms/core-banking/protocol/openid-connect/token", exchange ->
                respond(exchange, 400, "{\"error\":\"access_denied\"}"));
        DeviceAuthorizationClient client = new DeviceAuthorizationClient(
                configuration(), HttpClient.newHttpClient(), new PrintStream(new ByteArrayOutputStream()),
                duration -> {});

        assertThatThrownBy(client::authorize)
                .isInstanceOf(ProvisionerCliException.class)
                .hasMessageContaining("denied");
    }

    private CliConfiguration configuration() {
        return new CliConfiguration(issuer, apiBase, "identity-provisioner-cli");
    }

    private static String readBody(HttpExchange exchange) throws IOException {
        return new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] response = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, response.length);
        exchange.getResponseBody().write(response);
        exchange.close();
    }
}
