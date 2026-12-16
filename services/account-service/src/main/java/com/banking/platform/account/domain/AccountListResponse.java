package com.banking.platform.account.domain;

import java.util.List;

public record AccountListResponse(List<AccountSummaryResponse> accounts) {
    public AccountListResponse {
        accounts = List.copyOf(accounts);
    }
}
