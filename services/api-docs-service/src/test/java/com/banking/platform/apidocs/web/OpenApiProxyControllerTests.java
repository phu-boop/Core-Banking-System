package com.banking.platform.apidocs.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.banking.platform.apidocs.config.ApiDocsProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

class OpenApiProxyControllerTests {
    private HttpServer upstream;

    @AfterEach
    void stopUpstream() {
        if (upstream != null) {
            upstream.stop(0);
        }
    }

    @Test
    void unknownServiceReturnsNotFound() {
        OpenApiProxyController controller = new OpenApiProxyController(
                new ApiDocsProperties(Map.of()), new RestTemplate());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.specification("unknown"));
        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
    }

    @Test
    void validDocumentShapeCanBeReturned() throws Exception {
        ApiDocsProperties properties = new ApiDocsProperties(
                Map.of("identity", "http://localhost/v3/api-docs"));
        JsonNode document = new ObjectMapper().readTree(
                "{\"openapi\":\"3.1.0\",\"info\":{\"title\":\"Identity\",\"version\":\"1\"},\"paths\":{}}");

        assertEquals("3.1.0", document.get("openapi").asText());
        assertEquals("Identity", document.get("info").get("title").asText());
    }

    @Test
    void proxiesValidDocumentOverRealHttp() throws Exception {
        startUpstream(200, "application/json",
                "{\"openapi\":\"3.1.0\",\"info\":{\"title\":\"Account\",\"version\":\"1\"},\"paths\":{}}");

        JsonNode result = controller().specification("account");

        assertEquals("3.1.0", result.get("openapi").asText());
        assertEquals("Account", result.get("info").get("title").asText());
    }

    @Test
    void upstreamNotFoundBecomesBadGateway() throws Exception {
        startUpstream(404, "application/problem+json", "{\"title\":\"Not Found\"}");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller().specification("account"));
        assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
        assertTrue(error.getReason().contains("unavailable"));
    }

    @Test
    void invalidUpstreamJsonBecomesBadGateway() throws Exception {
        startUpstream(200, "text/plain", "not-json");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller().specification("account"));
        assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
    }

    @Test
    void unreachableUpstreamBecomesBadGateway() throws Exception {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }

        OpenApiProxyController controller = new OpenApiProxyController(
                new ApiDocsProperties(Map.of("account", "http://127.0.0.1:" + closedPort + "/v3/api-docs")),
                new RestTemplate());
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.specification("account"));
        assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
        assertTrue(error.getReason().contains("unavailable"));
    }

    private OpenApiProxyController controller() {
        return new OpenApiProxyController(
                new ApiDocsProperties(Map.of("account",
                        "http://127.0.0.1:" + upstream.getAddress().getPort() + "/v3/api-docs")),
                new RestTemplate());
    }

    private void startUpstream(int status, String contentType, String body) throws IOException {
        upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        upstream.createContext("/v3/api-docs", exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", contentType);
            exchange.sendResponseHeaders(status, bytes.length);
            try (var output = exchange.getResponseBody()) {
                output.write(bytes);
            }
        });
        upstream.start();
    }
}
