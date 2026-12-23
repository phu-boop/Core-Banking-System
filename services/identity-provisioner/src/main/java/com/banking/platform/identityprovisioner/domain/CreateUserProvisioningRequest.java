package com.banking.platform.identityprovisioner.domain;

import java.util.UUID;

/**
 * Input payload for POST /internal/v1/user-provisioning/requests
 */
public record CreateUserProvisioningRequest(
        String requestType,
        UUID branchId,
        UUID partyId,
        String username,
        String email,
        String firstName,
        String lastName,
        PartyInfo party,
        String kycReference,
        String customerRequestReference,
        UUID initialRoleVersionId,
        String note) {

    public record PartyInfo(
            String partyType,
            String displayName,
            IndividualProfile individualProfile) {}

    public record IndividualProfile(
            String firstName,
            String lastName,
            String dateOfBirth,
            String nationalIdHash) {}
}
