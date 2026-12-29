package com.banking.platform.identityprovisioner.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

final class ProvisioningRequestFile {
    private static final long MAX_BYTES = 64L * 1024;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private ProvisioningRequestFile() {}

    static String readObject(Path path) {
        try {
            long size = Files.size(path);
            if (size == 0 || size > MAX_BYTES) {
                throw new ProvisionerCliException("Request file must be between 1 byte and 64 KiB");
            }
            JsonNode body = OBJECT_MAPPER.readTree(Files.readString(path));
            if (body == null || !body.isObject()) {
                throw new ProvisionerCliException("Request file must contain one JSON object");
            }
            return OBJECT_MAPPER.writeValueAsString(body);
        } catch (IOException exception) {
            throw new ProvisionerCliException("Could not read the request JSON file", exception);
        }
    }
}
