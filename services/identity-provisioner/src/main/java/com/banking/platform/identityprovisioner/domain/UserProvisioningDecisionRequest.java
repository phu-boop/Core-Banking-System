package com.banking.platform.identityprovisioner.domain;

/**
 * Input payload for POST /internal/v1/user-provisioning/requests/{id}/decisions
 */
public record UserProvisioningDecisionRequest(
        String decision,
        String reason) {}
