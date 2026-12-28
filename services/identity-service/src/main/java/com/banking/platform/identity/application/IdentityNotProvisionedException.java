package com.banking.platform.identity.application;

import org.springframework.security.access.AccessDeniedException;

/**
 * Thrown when an authenticated token has no active identity mapping.
 * Maps to {@code AUTH.IDENTITY_NOT_PROVISIONED} / HTTP 403.
 */
public class IdentityNotProvisionedException extends AccessDeniedException {

    public IdentityNotProvisionedException(String message) {
        super(message);
    }
}
