package com.banking.platform.account.web;

import java.util.UUID;

public record CreateAccountOpeningRequest(
        UUID partyId,
        UUID branchId,
        String accountNumber,
        String kycReference,
        String customerRequestReference,
        String note) {
}
