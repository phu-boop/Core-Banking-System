package com.banking.platform.identityprovisioner.application.port.out;

import com.banking.platform.identityprovisioner.domain.CreateUserProvisioningRequest;
import java.util.UUID;

/**
 * Port for creating / validating Party records during user provisioning.
 */
public interface UserProvisioningPartyClient {

    /**
     * Create a new INDIVIDUAL Party for a NEW_CUSTOMER request.
     * Idempotent: same requestId returns same partyId.
     * Returns the party UUID.
     */
    UUID createParty(UUID requestId, UUID branchId,
                     CreateUserProvisioningRequest.PartyInfo partyInfo,
                     String correlationId);

    /**
     * Validate that a Party is ACTIVE and INDIVIDUAL.
     * Returns the validated partyId.
     * Throws runtime exception if not found or invalid.
     */
    UUID validateParty(UUID partyId, String correlationId);
}
