package com.banking.platform.account.domain;

import java.util.List;
import java.util.UUID;

public record StaffAccountListResponse(
        UUID branchId,
        List<StaffAccountSummaryResponse> items,
        int page,
        int size,
        long total) {
}
