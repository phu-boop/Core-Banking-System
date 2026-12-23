package com.banking.platform.identityprovisioner.domain;

import java.util.List;

public record UserProvisioningListResponse(
        List<UserProvisioningResponse> items,
        int page,
        int size,
        long total) {}
