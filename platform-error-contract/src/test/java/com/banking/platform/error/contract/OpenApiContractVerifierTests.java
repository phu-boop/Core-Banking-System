package com.banking.platform.error.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class OpenApiContractVerifierTests {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static JsonNode fullDescriptor() throws Exception {
        return OpenApiContractVerifier.loadDescriptor(OpenApiContractVerifier.resolveDescriptorPath());
    }

    /** Isolates one contract from the real descriptor so negative cases stay targeted. */
    private static JsonNode descriptorFor(String contractName) throws Exception {
        ObjectNode descriptor = MAPPER.createObjectNode();
        ArrayNode contracts = descriptor.putArray("contracts");
        for (JsonNode contract : fullDescriptor().path("contracts")) {
            if (contractName.equals(contract.path("name").asText())) {
                contracts.add(contract);
                return descriptor;
            }
        }
        throw new IllegalArgumentException("Unknown contract " + contractName);
    }

    private static void removeRequired(JsonNode spec, String schemaName, String field) {
        ArrayNode required = (ArrayNode) spec.path("components").path("schemas")
                .path(schemaName).path("required");
        for (int i = 0; i < required.size(); i++) {
            if (field.equals(required.get(i).asText())) {
                required.remove(i);
                return;
            }
        }
        throw new IllegalArgumentException("required field '" + field + "' not found in " + schemaName);
    }

    private static JsonNode validAccountsSpec() throws Exception {
        return MAPPER.readTree("""
                {
                  "openapi": "3.0.1",
                  "paths": {
                    "/v1/accounts": {
                      "get": {
                        "responses": {
                          "200": {
                            "content": {
                              "application/json": {
                                "schema": {"$ref": "#/components/schemas/AccountListResponse"}
                              }
                            }
                          }
                        }
                      }
                    }
                  },
                  "components": {
                    "schemas": {
                      "AccountListResponse": {
                        "type": "object",
                        "properties": {
                          "accounts": {
                            "type": "array",
                            "items": {"$ref": "#/components/schemas/AccountSummaryResponse"}
                          }
                        }
                      },
                      "AccountSummaryResponse": {
                        "type": "object",
                        "properties": {
                          "accountId": {"type": "string", "format": "uuid"},
                          "maskedAccountNumber": {"type": "string"},
                          "accountType": {"type": "string"},
                          "currency": {"type": "string"},
                          "status": {"type": "string"}
                        },
                        "required": ["accountId", "maskedAccountNumber", "accountType", "currency", "status"]
                      }
                    }
                  }
                }
                """);
    }

    private static JsonNode validTransferSpec() throws Exception {
        return MAPPER.readTree("""
                {
                  "openapi": "3.0.1",
                  "paths": {
                    "/v1/transfers/internal": {
                      "post": {
                        "parameters": [
                          {"name": "Idempotency-Key", "in": "header", "required": true,
                           "schema": {"type": "string"}}
                        ],
                        "requestBody": {
                          "content": {
                            "application/json": {
                              "schema": {"$ref": "#/components/schemas/RetailTransferRequest"}
                            }
                          }
                        },
                        "responses": {
                          "200": {
                            "content": {
                              "application/json": {
                                "schema": {"$ref": "#/components/schemas/RetailTransferRecord"}
                              }
                            }
                          }
                        }
                      }
                    }
                  },
                  "components": {
                    "schemas": {
                      "RetailTransferRequest": {
                        "type": "object",
                        "properties": {
                          "operationType": {"type": "string"},
                          "sourceAccountId": {"type": "string", "format": "uuid"},
                          "destinationAccountId": {"type": "string", "format": "uuid"},
                          "processingBranchId": {"type": "string", "format": "uuid"},
                          "amount": {"type": "string"},
                          "currency": {"type": "string"}
                        },
                        "required": ["operationType", "sourceAccountId", "destinationAccountId",
                                     "processingBranchId", "amount", "currency"]
                      },
                      "RetailTransferRecord": {
                        "type": "object",
                        "properties": {
                          "transferId": {"type": "string", "format": "uuid"},
                          "transactionId": {"type": "string", "format": "uuid"},
                          "operationType": {"type": "string"},
                          "sourceAccountId": {"type": "string", "format": "uuid"},
                          "destinationAccountId": {"type": "string", "format": "uuid"},
                          "processingBranchId": {"type": "string", "format": "uuid"},
                          "amount": {"type": "string"},
                          "currency": {"type": "string"},
                          "status": {"type": "string"},
                          "ledgerJournalId": {"type": "string", "format": "uuid", "nullable": true},
                          "correlationId": {"type": "string"},
                          "createdAt": {"type": "string", "format": "date-time"},
                          "updatedAt": {"type": "string", "format": "date-time"},
                          "failureCode": {"type": "string", "nullable": true}
                        },
                        "required": ["transferId", "transactionId", "operationType", "sourceAccountId",
                                     "destinationAccountId", "processingBranchId", "amount", "currency",
                                     "status", "ledgerJournalId", "correlationId"]
                      }
                    }
                  }
                }
                """);
    }

    @Test
    void acceptsValidAccountsSpec() throws Exception {
        assertThat(OpenApiContractVerifier.verify(validAccountsSpec(), descriptorFor("accounts"), "account-service"))
                .isEmpty();
    }

    @Test
    void detectsMissingPath() throws Exception {
        JsonNode spec = validAccountsSpec();
        ((ObjectNode) spec.path("paths")).remove("/v1/accounts");
        assertThat(OpenApiContractVerifier.verify(spec, descriptorFor("accounts"), "account-service"))
                .anyMatch(drift -> drift.contains("accounts") && drift.contains("missing OpenAPI path"));
    }

    @Test
    void detectsWrongHttpMethod() throws Exception {
        JsonNode spec = validAccountsSpec();
        ObjectNode path = (ObjectNode) spec.path("paths").path("/v1/accounts");
        path.set("post", path.remove("get"));
        assertThat(OpenApiContractVerifier.verify(spec, descriptorFor("accounts"), "account-service"))
                .anyMatch(drift -> drift.contains("accounts") && drift.contains("missing OpenAPI method"));
    }

    @Test
    void detectsMissingResponseStatus() throws Exception {
        JsonNode spec = validAccountsSpec();
        ((ObjectNode) spec.path("paths").path("/v1/accounts").path("get").path("responses")).remove("200");
        assertThat(OpenApiContractVerifier.verify(spec, descriptorFor("accounts"), "account-service"))
                .anyMatch(drift -> drift.contains("accounts") && drift.contains("missing OpenAPI response status"));
    }

    @Test
    void detectsMissingResponseField() throws Exception {
        JsonNode spec = validAccountsSpec();
        ObjectNode schema = (ObjectNode) spec.path("components").path("schemas").path("AccountSummaryResponse");
        ((ObjectNode) schema.path("properties")).remove("status");
        JsonNode descriptor = descriptorFor("accounts");
        // Remove the required expectation too: swagger-models drops required names absent from properties.
        ArrayNode requiredFields = (ArrayNode) descriptor.path("contracts").get(0)
                .path("openapi").path("response").path("requiredFields");
        for (int i = 0; i < requiredFields.size(); i++) {
            if ("status".equals(requiredFields.get(i).asText())) {
                requiredFields.remove(i);
                break;
            }
        }
        assertThat(OpenApiContractVerifier.verify(spec, descriptor, "account-service"))
                .anyMatch(drift -> drift.contains("accounts response") && drift.contains("missing field 'status'"));
    }

    @Test
    void detectsMissingRequiredField() throws Exception {
        JsonNode spec = validAccountsSpec();
        ObjectNode schema = (ObjectNode) spec.path("components").path("schemas").path("AccountSummaryResponse");
        removeRequired(spec, "AccountSummaryResponse", "currency");
        assertThat(OpenApiContractVerifier.verify(spec, descriptorFor("accounts"), "account-service"))
                .anyMatch(drift -> drift.contains("accounts response")
                        && drift.contains("field 'currency' is not marked required"));
    }

    @Test
    void acceptsValidTransferRequestResponseAndRequiredHeader() throws Exception {
        assertThat(OpenApiContractVerifier.verify(validTransferSpec(), descriptorFor("retail-transfer"), "transfer-service"))
                .isEmpty();
    }

    @Test
    void detectsMissingRequestField() throws Exception {
        JsonNode spec = validTransferSpec();
        ObjectNode schema = (ObjectNode) spec.path("components").path("schemas").path("RetailTransferRequest");
        ((ObjectNode) schema.path("properties")).remove("amount");
        removeRequired(spec, "RetailTransferRequest", "amount");
        assertThat(OpenApiContractVerifier.verify(spec, descriptorFor("retail-transfer"), "transfer-service"))
                .anyMatch(drift -> drift.contains("retail-transfer request") && drift.contains("missing field 'amount'"));
    }

    @Test
    void detectsMissingRequiredHeader() throws Exception {
        JsonNode spec = validTransferSpec();
        ((ObjectNode) spec.path("paths").path("/v1/transfers/internal").path("post")
                .path("parameters").get(0)).put("required", false);
        assertThat(OpenApiContractVerifier.verify(spec, descriptorFor("retail-transfer"), "transfer-service"))
                .anyMatch(drift -> drift.contains("missing required header 'Idempotency-Key'"));
    }

    @Test
    void descriptorDeclaresOpenApiExpectationsForAllFourBffContracts() throws Exception {
        Path descriptorPath = OpenApiContractVerifier.resolveDescriptorPath();
        JsonNode descriptor = OpenApiContractVerifier.loadDescriptor(descriptorPath);
        assertThat(descriptor.path("contracts")).hasSize(4);
        assertThat(descriptor.path("contracts"))
                .allSatisfy(contract -> assertThat(contract.path("openapi").path("service").asText()).isNotBlank());
    }
}
