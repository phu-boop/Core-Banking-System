package com.banking.platform.transfer.integration;

/**
 * Fail-fast technical failure: the configured service identity was rejected or could not be
 * obtained. This is NOT an ambiguous financial outcome and must never be classified as
 * PROCESSING/UNKNOWN, because no ledger journal could have been accepted with this identity.
 */
public class ServiceIdentityRejectedException extends RuntimeException {
    private final int statusCode;

    public ServiceIdentityRejectedException(String message, int statusCode) {
        super(message);
        this.statusCode = statusCode;
    }

    public int statusCode() {
        return statusCode;
    }
}
