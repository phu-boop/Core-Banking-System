package com.banking.platform.account.integration;

import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

/**
 * Fail-closed stub active when {@code account.branch.validation-enabled} is not enabled.
 * Ensures account-opening requests cannot bypass active Branch validation.
 */
@Component
@ConditionalOnMissingBean(
        value = BranchReferenceClient.class,
        ignored = StubBranchReferenceClient.class)
public class StubBranchReferenceClient implements BranchReferenceClient {
    private static final Logger log = LoggerFactory.getLogger(StubBranchReferenceClient.class);

    @Override
    public Optional<BranchReference> findById(UUID branchId, String correlationId) {
        log.warn("Branch reference client is not configured; failing closed: branchId={}, correlationId={}",
                branchId, correlationId);
        throw new BranchServiceUnavailableException(
                "Branch validation is not configured (set account.branch.validation-enabled=true)");
    }
}
