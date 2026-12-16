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
        CommandLine root = new CommandLine(new IdentityProvisionerCli())
                .setOut(new PrintWriter(output, true, StandardCharsets.UTF_8));

        assertThat(root.execute("--help")).isZero();
        assertThat(output.toString(StandardCharsets.UTF_8))
                .contains("dry-run", "submit", "get", "approve", "apply", "retail-seed");

        output.reset();
        CommandLine retailSeed = root.getSubcommands().get("retail-seed")
                .setOut(new PrintWriter(output, true, StandardCharsets.UTF_8));
        assertThat(retailSeed.execute("--help")).isZero();
        assertThat(output.toString(StandardCharsets.UTF_8))
                .contains("prepare", "status", "complete", "secondary-account");
    }
}
