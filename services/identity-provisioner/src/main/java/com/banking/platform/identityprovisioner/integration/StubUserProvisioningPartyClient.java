package com.banking.platform.identityprovisioner.integration;

import com.banking.platform.identityprovisioner.application.ProvisioningException;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningPartyClient;
import com.banking.platform.identityprovisioner.domain.CreateUserProvisioningRequest;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Stub implementation of {@link UserProvisioningPartyClient}.
 *
 * <p>Active when no real party client bean is registered. Throws
 * {@code 503 SERVICE_UNAVAILABLE} for any createParty call (NEW_CUSTOMER flow)
 * and passes through validation for LINK_EXISTING_PARTY (returns the given partyId).
 *
 * <p>Replace this with a real HTTP client bean that calls party-service when
 * the provisioner.user-provisioning.party-service-url property is configured.
 */
@Component
@ConditionalOnMissingBean(
        value = UserProvisioningPartyClient.class,
        ignored = StubUserProvisioningPartyClient.class)
public class StubUserProvisioningPartyClient implements UserProvisioningPartyClient {

    private static final Logger log =
            LoggerFactory.getLogger(StubUserProvisioningPartyClient.class);

    @Override
    public UUID createParty(UUID requestId,
                            UUID branchId,
                            CreateUserProvisioningRequest.PartyInfo partyInfo,
                            String correlationId) {
        log.warn("[USER-PROVISIONING] StubUserProvisioningPartyClient.createParty called — "
                + "no real party client configured. requestId={} correlationId={}",
                requestId, correlationId);
        throw new ProvisioningException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "PARTY_CLIENT_NOT_CONFIGURED",
                "No party service client is configured for user provisioning. "
                        + "Configure provisioner.user-provisioning.party-service-url.");
    }

    @Override
    public UUID validateParty(UUID partyId, String correlationId) {
        // Stub validation: optimistically accept the partyId.
        // A real implementation calls GET /v1/customers/{partyId} and checks ACTIVE + INDIVIDUAL.
        log.debug("[USER-PROVISIONING] StubUserProvisioningPartyClient.validateParty: "
                + "stub pass-through for partyId={}", partyId);
        return partyId;
    }
}
