package com.banking.platform.identityprovisioner.domain;

/**
 * Input payload for POST /internal/v1/user-provisioning/requests/{id}/apply
 */
public record UserProvisioningApplyRequest(String payloadHash) {}
