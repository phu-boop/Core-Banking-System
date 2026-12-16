package com.banking.platform.transfer.integration;

import java.util.UUID;

public interface AccountEligibilityClient {
    AccountEligibilityResponse get(UUID accountId, String accessToken);

    record AccountEligibilityResponse(
            UUID accountId,
            UUID partyId,
            String accountType,
            String currency,
            String status) {
    }
}
