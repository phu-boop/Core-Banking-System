package com.banking.platform.transfer.integration;

import java.util.UUID;

public interface AccountEligibilityClient {
    AccountEligibilityResponse get(UUID accountId, String accessToken);

    default RecipientSummaryResponse getRecipientSummary(UUID accountId, String accessToken) {
        return null;
    }

    record AccountEligibilityResponse(
            UUID accountId,
            UUID partyId,
            String accountType,
            String currency,
            String status) {
    }

    record RecipientSummaryResponse(
            UUID accountId,
            String maskedAccountNumber,
            String accountType,
            String currency,
            String status,
            boolean eligible) {
    }
}
