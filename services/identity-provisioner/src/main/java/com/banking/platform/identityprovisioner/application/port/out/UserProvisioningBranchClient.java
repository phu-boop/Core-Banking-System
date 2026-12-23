package com.banking.platform.identityprovisioner.application.port.out;

import java.util.UUID;

/**
 * Port for validating that a Branch exists and is ACTIVE during user provisioning.
 */
public interface UserProvisioningBranchClient {

    /**
     * Validate that the Branch exists and is ACTIVE.
     * Returns the validated branchId.
     * Throws runtime exception if not found, inactive, or the service is unavailable.
     */
    UUID validateBranch(UUID branchId, String correlationId);
}
