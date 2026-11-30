package com.banking.platform.identityprovisioner.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;

final class DeviceAuthorizationClient {
    private static final String DEVICE_CODE_GRANT =
            "urn:ietf:params:oauth:grant-type:device_code";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final CliConfiguration configuration;
    private final HttpClient httpClient;
    private final PrintStream output;
    private final Sleeper sleeper;

    DeviceAuthorizationClient(CliConfiguration configuration) {
        this(configuration,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(),
                System.out,
                duration -> Thread.sleep(duration.toMillis()));
    }

    DeviceAuthorizationClient(
            CliConfiguration configuration, HttpClient httpClient, PrintStream output, Sleeper sleeper) {
        this.configuration = configuration;
        this.httpClient = httpClient;
        this.output = output;
        this.sleeper = sleeper;
    }

    String authorize() {
        DeviceCode deviceCode = requestDeviceCode();
        output.println("Sign in to Identity Provisioner:");
        output.println("  Verification URL: " + deviceCode.verificationUri());
        output.println("  User code: " + deviceCode.userCode());
        output.println("Waiting for authorization...");

        long deadlineNanos = System.nanoTime() + Duration.ofSeconds(deviceCode.expiresIn()).toNanos();
        int intervalSeconds = Math.max(1, deviceCode.interval());
        while (System.nanoTime() < deadlineNanos) {
            pause(intervalSeconds);
            HttpResponse<String> response = sendForm(
                    configuration.tokenEndpoint(),
                    "grant_type=" + encode(DEVICE_CODE_GRANT)
                            + "&device_code=" + encode(deviceCode.deviceCode())
                            + "&client_id=" + encode(configuration.clientId()));
            JsonNode body = parseJson(response.body(), "Keycloak token endpoint");

            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                String accessToken = body.path("access_token").asText();
                String tokenType = body.path("token_type").asText();
                if (accessToken.isBlank() || !"bearer".equals(tokenType.toLowerCase(Locale.ROOT))) {
                    throw new ProvisionerCliException(
                            "Keycloak returned an invalid bearer-token response");
                }
                return accessToken;
            }

            String error = body.path("error").asText();
            if ("authorization_pending".equals(error)) {
                continue;
            }
            if ("slow_down".equals(error)) {
                intervalSeconds += 5;
                continue;
            }
            if ("access_denied".equals(error)) {
                throw new ProvisionerCliException("The operator denied the Keycloak sign-in request");
            }
            if ("expired_token".equals(error)) {
                throw new ProvisionerCliException("The Keycloak device code expired; run the command again");
            }
            throw new ProvisionerCliException(
                    "Keycloak token request failed with HTTP " + response.statusCode()
                            + (error.isBlank() ? "" : " (" + error + ")"));
        }
        throw new ProvisionerCliException("The Keycloak device code expired; run the command again");
    }

    private DeviceCode requestDeviceCode() {
        HttpResponse<String> response = sendForm(
                configuration.deviceAuthorizationEndpoint(),
                "client_id=" + encode(configuration.clientId()) + "&scope=openid");
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new ProvisionerCliException(
                    "Keycloak device authorization failed with HTTP " + response.statusCode());
        }
        JsonNode body = parseJson(response.body(), "Keycloak device authorization endpoint");
        String deviceCode = body.path("device_code").asText();
        String userCode = body.path("user_code").asText();
        String verificationUri = body.path("verification_uri").asText();
        int expiresIn = body.path("expires_in").asInt(0);
        int interval = body.path("interval").asInt(5);
        if (deviceCode.isBlank() || userCode.isBlank() || expiresIn < 1 || expiresIn > 3600) {
            throw new ProvisionerCliException(
                    "Keycloak returned an invalid device authorization response");
        }
        return new DeviceCode(deviceCode, userCode, validateVerificationUri(verificationUri),
                expiresIn, interval);
    }

    private URI validateVerificationUri(String value) {
        try {
            URI uri = URI.create(value);
            if (!uri.isAbsolute() || uri.getHost() == null || uri.getUserInfo() != null
                    || !("https".equalsIgnoreCase(uri.getScheme())
                            || ("http".equalsIgnoreCase(uri.getScheme())
                                    && isLoopback(uri.getHost())))) {
                throw new IllegalArgumentException("Invalid URI");
            }
            return uri;
        } catch (IllegalArgumentException exception) {
            throw new ProvisionerCliException(
                    "Keycloak returned an invalid verification URL", exception);
        }
    }

    private static boolean isLoopback(String host) {
        return "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host)
                || "::1".equals(host) || "[::1]".equals(host);
    }

    private HttpResponse<String> sendForm(URI uri, String form) {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();
        try {
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException exception) {
            throw new ProvisionerCliException("Could not reach the Keycloak authorization endpoint", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ProvisionerCliException("Keycloak authorization was interrupted", exception);
        }
    }

    private static JsonNode parseJson(String json, String endpointName) {
        try {
            return OBJECT_MAPPER.readTree(json);
        } catch (IOException exception) {
            throw new ProvisionerCliException(
                    endpointName + " returned an invalid JSON response", exception);
        }
    }

    private void pause(int seconds) {
        try {
            sleeper.sleep(Duration.ofSeconds(seconds));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ProvisionerCliException("Keycloak authorization was interrupted", exception);
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    @FunctionalInterface
    interface Sleeper {
        void sleep(Duration duration) throws InterruptedException;
    }

    private record DeviceCode(
            String deviceCode, String userCode, URI verificationUri, int expiresIn, int interval) {}
}
