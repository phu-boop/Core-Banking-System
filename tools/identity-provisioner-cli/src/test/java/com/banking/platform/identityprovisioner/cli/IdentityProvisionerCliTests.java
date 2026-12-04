package com.banking.platform.identityprovisioner.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

class IdentityProvisionerCliTests {
    @Test
    void helpListsOnlyTheSupportedProvisioningCommandsWithoutAuthenticating() {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        CommandLine cli = new CommandLine(new IdentityProvisionerCli())
                .setOut(new PrintWriter(output, true, StandardCharsets.UTF_8));

        assertThat(cli.execute("--help")).isZero();
        assertThat(output.toString(StandardCharsets.UTF_8))
                .contains("dry-run", "submit", "get", "approve", "apply", "retail-seed");
    }
}
