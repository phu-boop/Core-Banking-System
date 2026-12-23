package com.banking.platform.identityprovisioner.domain;

/**
 * Input payload for POST /internal/v1/user-provisioning/requests/{id}/activate
 */
public record UserProvisioningActivateRequest(
        String activationReference,
        String note) {}
