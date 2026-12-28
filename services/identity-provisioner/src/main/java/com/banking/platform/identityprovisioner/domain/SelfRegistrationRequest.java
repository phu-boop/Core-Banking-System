package com.banking.platform.identityprovisioner.domain;

public record SelfRegistrationRequest(
        String requestType,       // "NEW_CUSTOMER" or "LINK_EXISTING_PARTY"
        String username,
        String email,
        String firstName,
        String lastName,
        String dateOfBirth,       // ISO-8601 date: yyyy-MM-dd
        String nationalIdHash,    // optional hex hash (32-128 chars)
        String partyId,           // required for LINK_EXISTING_PARTY
        String displayName,       // required for NEW_CUSTOMER
        String note               // optional
) {
}
