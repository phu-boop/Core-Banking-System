package com.banking.platform.identityprovisioner.domain;

import java.util.List;

public record AssignableRoleVersionListResponse(
        List<AssignableRoleVersionResponse> items) {
}
