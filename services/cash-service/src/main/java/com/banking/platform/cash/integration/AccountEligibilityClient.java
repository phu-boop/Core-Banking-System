package com.banking.platform.cash.integration;

import java.util.UUID;

public interface AccountEligibilityClient {
    StaffAccountEligibility getEligibility(UUID accountId, String correlationId);

    record StaffAccountEligibility(
            UUID accountId,
            String maskedAccountNumber,
            String currency,
            String status,
            boolean eligible) {}
}
