package com.banking.platform.error.contract;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Offline OpenAPI contract verifier for the file-based BFF contract descriptor.
 *
 * <p>Reads a Springdoc-generated {@code /v3/api-docs} document with Jackson and
 * {@link OpenAPI}, then checks endpoints, HTTP methods, status codes, request/response
 * schemas, declared properties, required fields and required headers against
 * {@code frontend/packages/api-contracts/contracts/bff-api-contracts.json}.
 *
 * <p>No broker, network call or additional runtime dependency is required.
 */
public final class OpenApiContractVerifier {
    public static final String DEFAULT_DESCRIPTOR_PATH =
            "frontend/packages/api-contracts/contracts/bff-api-contracts.json";
    public static final String DESCRIPTOR_PATH_PROPERTY = "openapi.contract.descriptor";

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .configure(com.fasterxml.jackson.databind.MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS, true);

    private OpenApiContractVerifier() {
    }

    public static Path resolveDescriptorPath() {
        String configured = System.getProperty(DESCRIPTOR_PATH_PROPERTY);
        if (configured != null && !configured.isBlank()) {
            return Path.of(configured);
        }
        Path directory = Path.of("").toAbsolutePath();
        while (directory != null) {
            Path candidate = directory.resolve(DEFAULT_DESCRIPTOR_PATH);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
            directory = directory.getParent();
        }
        throw new IllegalStateException(
                "Unable to locate " + DEFAULT_DESCRIPTOR_PATH
                        + " from the current working directory; set -D" + DESCRIPTOR_PATH_PROPERTY);
    }

    public static JsonNode loadDescriptor(Path descriptorPath) throws IOException {
        return MAPPER.readTree(descriptorPath.toFile());
    }

    /** Verifies all OpenAPI expectations for one service listed in the descriptor. */
    public static List<String> verify(JsonNode openApiSpec, Path descriptorPath, String serviceName)
            throws IOException {
        return verify(openApiSpec, loadDescriptor(descriptorPath), serviceName);
    }

    public static List<String> verify(JsonNode openApiSpec, JsonNode descriptor, String serviceName)
            throws IOException {
        OpenAPI api = MAPPER.treeToValue(openApiSpec, OpenAPI.class);
        List<String> drifts = new ArrayList<>();
        for (JsonNode contract : descriptor.path("contracts")) {
            JsonNode expectation = contract.path("openapi");
            if (expectation.isObject() && serviceName.equals(expectation.path("service").asText())) {
                drifts.addAll(verify(api, contract.path("name").asText("unknown"),
                        expectation, contract.path("fields")));
            }
        }
        return drifts;
    }

    /** Verifies a single expectation against a parsed OpenAPI document. */
    public static List<String> verify(OpenAPI api, String contractName, JsonNode expectation) {
        return verify(api, contractName, expectation, expectation.path("fields"));
    }

    private static List<String> verify(OpenAPI api, String contractName,
                                       JsonNode expectation, JsonNode responseFields) {
        List<String> drifts = new ArrayList<>();
        String path = text(expectation, "path");
        String method = text(expectation, "method").toLowerCase(Locale.ROOT);
        String status = text(expectation, "status");

        PathItem pathItem = api.getPaths() == null ? null : api.getPaths().get(path);
        if (pathItem == null) {
            drifts.add(contractName + ": missing OpenAPI path " + method.toUpperCase(Locale.ROOT) + " " + path);
            return drifts;
        }
        PathItem.HttpMethod httpMethod;
        try {
            httpMethod = PathItem.HttpMethod.valueOf(method.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            drifts.add(contractName + ": unsupported HTTP method '" + method + "'");
            return drifts;
        }
        Operation operation = pathItem.readOperationsMap().get(httpMethod);
        if (operation == null) {
            drifts.add(contractName + ": missing OpenAPI method " + method.toUpperCase(Locale.ROOT) + " " + path);
            return drifts;
        }
        ApiResponse response = operation.getResponses() == null ? null : operation.getResponses().get(status);
        if (response == null) {
            drifts.add(contractName + ": missing OpenAPI response status " + status + " on " + method + " " + path);
            return drifts;
        }

        JsonNode responseExpectation = expectation.path("response");
        Schema<?> responseRoot = contentSchema(response.getContent());
        if (responseRoot == null) {
            drifts.add(contractName + ": missing JSON response content schema on " + status + " " + path);
        } else {
            String fieldsPath = text(responseExpectation, "fieldsPath");
            Schema<?> target = followSchemaPath(api, responseRoot, fieldsPath,
                    new HashSet<>(), drifts, contractName + " response");
            if (target != null) {
                checkSchema(api, contractName + " response", target, responseExpectation,
                        responseFields, text(responseExpectation, "schema"), new HashSet<>(), drifts);
            }
        }

        JsonNode requestExpectation = expectation.path("request");
        if (!requestExpectation.isObject() || requestExpectation.isEmpty()) {
            return drifts;
        }
        RequestBody requestBody = operation.getRequestBody();
        Schema<?> requestRoot = requestBody == null ? null : contentSchema(requestBody.getContent());
        if (requestRoot == null) {
            drifts.add(contractName + ": missing JSON request body schema on " + method + " " + path);
        } else {
            checkSchema(api, contractName + " request", requestRoot, requestExpectation,
                    requestExpectation.path("fields"), text(requestExpectation, "schema"),
                    new HashSet<>(), drifts);
        }
        for (String header : strings(requestExpectation, "requiredHeaders")) {
            boolean present = operation.getParameters() != null && operation.getParameters().stream()
                    .anyMatch(parameter -> "header".equalsIgnoreCase(parameter.getIn())
                            && header.equalsIgnoreCase(parameter.getName())
                            && Boolean.TRUE.equals(parameter.getRequired()));
            if (!present) {
                drifts.add(contractName + ": missing required header '" + header + "' on "
                        + method.toUpperCase(Locale.ROOT) + " " + path);
            }
        }
        return drifts;
    }

    private static void checkSchema(OpenAPI api, String label, Schema<?> schema, JsonNode expectation,
                                    JsonNode fieldsNode, String expectedRefName,
                                    Set<String> visited, List<String> drifts) {
        Schema<?> resolved = resolveRef(api, schema, visited, drifts, label);
        if (resolved == null) {
            drifts.add(label + ": unresolved $ref '" + (schema == null ? "" : schema.get$ref()) + "'");
            return;
        }
        String actualRefName = simpleRefName(schema);
        if (!expectedRefName.isBlank() && !expectedRefName.equals(actualRefName)) {
            drifts.add(label + ": expected schema '" + expectedRefName + "' but found '"
                    + (actualRefName.isBlank() ? String.valueOf(resolved.getType()) : actualRefName) + "'");
        }
        Map<String, Schema> properties = resolved.getProperties() == null
                ? Collections.emptyMap() : resolved.getProperties();
        List<String> required = resolved.getRequired() == null
                ? Collections.emptyList() : resolved.getRequired();
        for (String field : stringArray(fieldsNode)) {
            if (!properties.containsKey(field)) {
                drifts.add(label + ": missing field '" + field + "' (available: " + properties.keySet() + ")");
            }
        }
        for (String field : strings(expectation, "requiredFields")) {
            if (!required.contains(field)) {
                drifts.add(label + ": field '" + field + "' is not marked required (required: " + required + ")");
            }
        }
    }

    private static Schema<?> contentSchema(Map<String, MediaType> content) {
        if (content == null || content.isEmpty()) {
            return null;
        }
        MediaType mediaType = content.get("application/json");
        if (mediaType == null) {
            mediaType = content.values().iterator().next();
        }
        return mediaType == null ? null : mediaType.getSchema();
    }

    /** Follows slash-separated steps such as {@code properties/accounts/items} or {@code items}. */
    private static Schema<?> followSchemaPath(OpenAPI api, Schema<?> root, String fieldsPath,
                                              Set<String> visited, List<String> drifts, String label) {
        if (fieldsPath == null || fieldsPath.isBlank()) {
            return root;
        }
        Schema<?> current = root;
        for (String step : fieldsPath.split("/")) {
            current = resolveRef(api, current, visited, drifts, label);
            if (current == null) {
                return null;
            }
            if (step.equals("items")) {
                current = current.getItems();
            } else {
                Map<String, Schema> properties = current.getProperties();
                current = properties == null ? null : properties.get(step);
            }
            if (current == null) {
                drifts.add(label + ": missing schema segment '" + step + "' in '" + fieldsPath + "'");
                return null;
            }
        }
        return current;
    }

    private static Schema<?> resolveRef(OpenAPI api, Schema<?> schema,
                                        Set<String> visited, List<String> drifts, String label) {
        Schema<?> current = schema;
        while (current != null && current.get$ref() != null) {
            String ref = current.get$ref();
            if (!visited.add(ref)) {
                drifts.add(label + ": cyclic $ref '" + ref + "'");
                return null;
            }
            if (!ref.startsWith("#/components/schemas/")) {
                drifts.add(label + ": unsupported $ref '" + ref + "'");
                return null;
            }
            Components components = api.getComponents();
            Map<String, Schema> schemas = components == null ? null : components.getSchemas();
            current = schemas == null ? null : schemas.get(ref.substring("#/components/schemas/".length()));
        }
        return current;
    }

    private static String simpleRefName(Schema<?> schema) {
        if (schema == null || schema.get$ref() == null) {
            return "";
        }
        String ref = schema.get$ref();
        return ref.substring(ref.lastIndexOf('/') + 1);
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? "" : value.asText();
    }

    private static List<String> strings(JsonNode node, String field) {
        return stringArray(node.path(field));
    }

    private static List<String> stringArray(JsonNode array) {
        if (!array.isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : array) {
            values.add(item.asText());
        }
        return values;
    }
}
