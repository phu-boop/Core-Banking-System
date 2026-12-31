package com.banking.platform.party.domain;

import java.util.List;
import java.util.UUID;

public record PartyLookupResponse(
        UUID branchId,
        List<PartySummaryResponse> items,
        long total) {}
