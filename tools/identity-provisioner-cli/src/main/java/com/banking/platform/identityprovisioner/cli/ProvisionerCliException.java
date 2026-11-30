package com.banking.platform.identityprovisioner.cli;

public class ProvisionerCliException extends RuntimeException {
    public ProvisionerCliException(String message) {
        super(message);
    }

    public ProvisionerCliException(String message, Throwable cause) {
        super(message, cause);
    }
}
