package com.banking.platform.identityprovisioner.integration;

public class SeedIntegrationException extends RuntimeException {
    private final String code;
    private final boolean conflict;

    public SeedIntegrationException(String code, boolean conflict) {
        super(code);
        this.code = code;
        this.conflict = conflict;
    }

    public SeedIntegrationException(String code, boolean conflict, Throwable cause) {
        super(code, cause);
        this.code = code;
        this.conflict = conflict;
    }

    public String code() {
        return code;
    }

    public boolean conflict() {
        return conflict;
    }
}
