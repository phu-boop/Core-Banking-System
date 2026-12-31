package com.banking.platform.account.domain;

import java.util.List;

public record AccountLifecycleListResponse(
        List<AccountLifecycleResponse> items,
        int page,
        int size,
        long total) {}
