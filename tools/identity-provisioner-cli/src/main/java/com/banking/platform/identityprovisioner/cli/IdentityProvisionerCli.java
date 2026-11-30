package com.banking.platform.identityprovisioner.cli;

import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.Callable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.ParentCommand;
import picocli.CommandLine.Spec;
import picocli.CommandLine.Model.CommandSpec;

@Command(
        name = "identity-provisioner",
        description = "Submit and approve controlled Identity Role Assignment changes.",
        mixinStandardHelpOptions = true,
        subcommands = {
            IdentityProvisionerCli.DryRunCommand.class,
            IdentityProvisionerCli.SubmitCommand.class,
            IdentityProvisionerCli.GetCommand.class,
            IdentityProvisionerCli.ApproveCommand.class,
            IdentityProvisionerCli.ApplyCommand.class
        })
public final class IdentityProvisionerCli implements Runnable {
    @Option(names = "--issuer", description = "Keycloak realm issuer URL (or KEYCLOAK_ISSUER_URI)")
    private String issuer;

    @Option(names = "--api-url", description = "Provisioner API base URL (or IDENTITY_PROVISIONER_API_URL)")
    private String apiUrl;

    @Option(names = "--client-id", description = "OIDC client ID")
    private String clientId;

    @Spec
    private CommandSpec commandSpec;

    public static void main(String[] args) {
        CommandLine commandLine = new CommandLine(new IdentityProvisionerCli());
        commandLine.setExecutionExceptionHandler((exception, line, parseResult) -> {
            Throwable reported = exception.getCause() == null ? exception : exception.getCause();
            String message = reported.getMessage();
            System.err.println("Error: " + (message == null ? reported.getClass().getSimpleName() : message));
            return 2;
        });
        int exitCode = commandLine.execute(args);
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    @Override
    public void run() {
        commandSpec.commandLine().usage(System.out);
    }

    private CliConfiguration configuration() {
        return CliConfiguration.fromEnvironment(issuer, apiUrl, clientId);
    }

    private ProvisioningApiClient authenticatedApiClient() {
        CliConfiguration configuration = configuration();
        String accessToken = new DeviceAuthorizationClient(configuration).authorize();
        return new ProvisioningApiClient(configuration, accessToken);
    }

    private static UUID parseRequestId(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            throw new ProvisionerCliException("Request ID must be a UUID", exception);
        }
    }

    private static String validatePayloadHash(String value) {
        if (value == null || !value.matches("[0-9a-f]{64}")) {
            throw new ProvisionerCliException(
                    "Payload hash must be 64 lowercase hexadecimal characters");
        }
        return value;
    }

    @Command(name = "dry-run", description = "Validate a JSON request without changing Identity.")
    static final class DryRunCommand implements Callable<Integer> {
        @ParentCommand
        private IdentityProvisionerCli parent;

        @Parameters(index = "0", paramLabel = "REQUEST.json")
        private Path requestFile;

        @Override
        public Integer call() {
            String requestJson = ProvisioningRequestFile.readObject(requestFile);
            ProvisioningApiClient client = parent.authenticatedApiClient();
            System.out.println(client.dryRun(requestJson));
            return 0;
        }
    }

    @Command(name = "submit", description = "Submit a JSON request for distinct approval.")
    static final class SubmitCommand implements Callable<Integer> {
        @ParentCommand
        private IdentityProvisionerCli parent;

        @Parameters(index = "0", paramLabel = "REQUEST.json")
        private Path requestFile;

        @Option(names = "--idempotency-key", required = true, paramLabel = "KEY")
        private String idempotencyKey;

        @Override
        public Integer call() {
            if (idempotencyKey.isBlank() || idempotencyKey.length() > 128) {
                throw new ProvisionerCliException(
                        "Idempotency key must be non-empty and at most 128 characters");
            }
            String requestJson = ProvisioningRequestFile.readObject(requestFile);
            ProvisioningApiClient client = parent.authenticatedApiClient();
            System.out.println(client.submit(requestJson, idempotencyKey));
            return 0;
        }
    }

    @Command(name = "get", description = "Read a known provisioning request.")
    static final class GetCommand implements Callable<Integer> {
        @ParentCommand
        private IdentityProvisionerCli parent;

        @Parameters(index = "0", paramLabel = "REQUEST_ID")
        private String requestId;

        @Override
        public Integer call() {
            UUID id = parseRequestId(requestId);
            ProvisioningApiClient client = parent.authenticatedApiClient();
            System.out.println(client.get(id));
            return 0;
        }
    }

    @Command(name = "approve", description = "Approve a request using its immutable payload hash.")
    static final class ApproveCommand implements Callable<Integer> {
        @ParentCommand
        private IdentityProvisionerCli parent;

        @Parameters(index = "0", paramLabel = "REQUEST_ID")
        private String requestId;

        @Parameters(index = "1", paramLabel = "PAYLOAD_HASH")
        private String payloadHash;

        @Override
        public Integer call() {
            UUID id = parseRequestId(requestId);
            String hash = validatePayloadHash(payloadHash);
            ProvisioningApiClient client = parent.authenticatedApiClient();
            System.out.println(client.approve(id, hash));
            return 0;
        }
    }

    @Command(name = "apply", description = "Apply a previously approved request.")
    static final class ApplyCommand implements Callable<Integer> {
        @ParentCommand
        private IdentityProvisionerCli parent;

        @Parameters(index = "0", paramLabel = "REQUEST_ID")
        private String requestId;

        @Parameters(index = "1", paramLabel = "PAYLOAD_HASH")
        private String payloadHash;

        @Override
        public Integer call() {
            UUID id = parseRequestId(requestId);
            String hash = validatePayloadHash(payloadHash);
            ProvisioningApiClient client = parent.authenticatedApiClient();
            System.out.println(client.apply(id, hash));
            return 0;
        }
    }
}
