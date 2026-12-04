package com.banking.platform.identityprovisioner.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class ProvisionerArchitectureTests {
    private static final Pattern FORBIDDEN_IMPORT = Pattern.compile(
            "^\\s*import\\s+(?:org\\.springframework\\.jdbc\\.|"
                    + "com\\.banking\\.platform\\.identityprovisioner\\.persistence\\.)",
            Pattern.MULTILINE);

    @Test
    void applicationLayerDoesNotDependOnJdbcOrPersistence() throws IOException {
        Path applicationSource = Path.of(
                System.getProperty("identity.provisioner.basedir"),
                "src/main/java/com/banking/platform/identityprovisioner/application");

        try (Stream<Path> sources = Files.walk(applicationSource)) {
            sources.filter(path -> path.toString().endsWith(".java"))
                    .forEach(path -> assertThat(hasForbiddenImport(path))
                            .as("application source %s", path)
                            .isFalse());
        }
    }

    private boolean hasForbiddenImport(Path source) {
        try {
            return FORBIDDEN_IMPORT.matcher(Files.readString(source)).find();
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read application source " + source, exception);
        }
    }
}
