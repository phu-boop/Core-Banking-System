package com.banking.platform.identity.domain;

import java.util.List;

public record IdentityUserDirectoryResponse(
        List<IdentityUserDirectoryEntry> users,
        long total,
        int offset,
        int limit) {

    public IdentityUserDirectoryResponse {
        users = List.copyOf(users);
    }
}
