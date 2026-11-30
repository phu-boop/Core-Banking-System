package com.banking.platform.corporate.application;

import java.util.UUID;

public interface ApproverEligibilityClient {
    boolean isEligible(UUID organizationId, UUID userId,
                       String roleCode, String mandateScope);
}
