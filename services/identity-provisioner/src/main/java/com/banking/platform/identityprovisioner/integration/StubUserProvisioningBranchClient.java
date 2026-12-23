package com.banking.platform.identityprovisioner.integration;

import com.banking.platform.identityprovisioner.application.ProvisioningException;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningBranchClient;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Stub {@link UserProvisioningBranchClient} active when branch validation is not configured.
 *
 * <p>Fails closed with {@code 503 SERVICE_UNAVAILABLE} (spec: branch-service unavailable or
 * unconfigured must not allow request creation).
 */
@Component
@ConditionalOnMissingBean(
        value = UserProvisioningBranchClient.class,
        ignored = StubUserProvisioningBranchClient.class)
public class StubUserProvisioningBranchClient implements UserProvisioningBranchClient {

    private static final Logger log =
            LoggerFactory.getLogger(StubUserProvisioningBranchClient.class);

    @Override
    public UUID validateBranch(UUID branchId, String correlationId) {
        log.warn("[USER-PROVISIONING] StubUserProvisioningBranchClient.validateBranch called — "
                + "no branch-service client configured. branchId={} correlationId={}",
                branchId, correlationId);
        throw new ProvisioningException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "BRANCH_CLIENT_NOT_CONFIGURED",
                "No branch service client is configured for user provisioning. "
                        + "Configure provisioner.user-provisioning.branch-validation-enabled=true.");
    }
}
