package com.banking.platform.account.domain;

import java.util.List;

public record AccountOpeningListResponse(
        List<AccountOpeningSummaryResponse> items,
        int page,
        int size,
        long total) {
}
