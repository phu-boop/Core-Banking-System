package com.banking.platform.party.integration;

public class IdentityServiceUnavailableException extends RuntimeException {
    public IdentityServiceUnavailableException() {
        super("Identity authorization is unavailable");
    }

    public IdentityServiceUnavailableException(Throwable cause) {
        super("Identity authorization is unavailable", cause);
    }
}
