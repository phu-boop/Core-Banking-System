package com.banking.platform.transfer.integration;

public class IdentityServiceUnavailableException extends RuntimeException {
    public IdentityServiceUnavailableException() {
        super("Identity authorization is unavailable");
    }

    public IdentityServiceUnavailableException(Throwable cause) {
        super("Identity authorization is unavailable", cause);
    }
}
