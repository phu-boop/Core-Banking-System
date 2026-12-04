package com.banking.platform.identityprovisioner.application;

public class RetailSeedStateConflictException extends RuntimeException {
    public RetailSeedStateConflictException() {
        super("Stored Retail seed state conflicts with the requested stage");
    }
}
