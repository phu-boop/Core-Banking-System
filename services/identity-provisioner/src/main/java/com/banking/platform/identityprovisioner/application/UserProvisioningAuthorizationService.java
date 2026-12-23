package com.banking.platform.identityprovisioner.application;

import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository.Operator;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningRepository;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

/**
 * Resolves Identity grants for user provisioning endpoints.
 *
 * <p>Authorization model:
 * <ul>
 *   <li>Teller/RM: active Identity mapping + grant {@code user-provisioning:request} scope
 *       {@code BRANCH} with scopeId == branchId
 *   <li>Branch Manager/Approver: active Identity mapping + grant
 *       {@code user-provisioning:approve} scope {@code BRANCH} with scopeId == branchId
 *   <li>Read-only: active Identity mapping + grant {@code user-provisioning:read} scope
 *       {@code BRANCH} with scopeId == branchId (or any of request/approve grants)
 *   <li>IAM Operator: Keycloak client role {@code operator} + active Identity mapping
 *       (resolved via ProvisioningRepository.findActiveOperator, same as existing flow)
 * </ul>
 *
 * <p>We do NOT trust claims in the JWT for business permissions; we always resolve from
 * the Identity DB (REQ-AUTH-001).
 */
@Service
public class UserProvisioningAuthorizationService {

    private final ProvisioningRepository provisioningRepository;
    private final UserProvisioningRepository userProvisioningRepository;

    public UserProvisioningAuthorizationService(
            ProvisioningRepository provisioningRepository,
            UserProvisioningRepository userProvisioningRepository) {
        this.provisioningRepository = provisioningRepository;
        this.userProvisioningRepository = userProvisioningRepository;
    }

    /**
     * Require the caller to have an active Identity mapping and the grant
     * {@code user-provisioning:request} with scope {@code BRANCH} and scopeId == branchId.
     */
    public Operator requireRequestGrant(Jwt jwt, UUID branchId) {
        Operator op = resolveActiveOperator(jwt);
        requireGrant(op.userId(), "user-provisioning:request", branchId);
        return op;
    }

    /**
     * Require the caller to have an active Identity mapping and the grant
     * {@code user-provisioning:approve} with scope {@code BRANCH} and scopeId == branchId.
     */
    public Operator requireApproveGrant(Jwt jwt, UUID branchId) {
        Operator op = resolveActiveOperator(jwt);
        requireGrant(op.userId(), "user-provisioning:approve", branchId);
        return op;
    }

    /**
     * Require the caller to have an active Identity mapping and at least one of:
     * {@code user-provisioning:read}, {@code user-provisioning:request}, or
     * {@code user-provisioning:approve} with scope {@code BRANCH} and scopeId == branchId.
     */
    public Operator requireReadGrant(Jwt jwt, UUID branchId) {
        Operator op = resolveActiveOperator(jwt);
        boolean hasRead = userProvisioningRepository.hasGrant(op.userId(), "user-provisioning:read", branchId)
                || userProvisioningRepository.hasGrant(op.userId(), "user-provisioning:request", branchId)
                || userProvisioningRepository.hasGrant(op.userId(), "user-provisioning:approve", branchId);
        if (!hasRead) {
            throw failure(HttpStatus.FORBIDDEN, "GRANT_REQUIRED",
                    "Active grant user-provisioning:read on the requested branch is required");
        }
        return op;
    }

    /**
     * Require the caller to have the client role {@code operator} (enforced by Spring Security
     * {@code @PreAuthorize} on the controller) AND an active Identity mapping.
     */
    public Operator requireOperatorRole(Jwt jwt) {
        return resolveActiveOperator(jwt);
    }

    // ---- private helpers ----

    private Operator resolveActiveOperator(Jwt jwt) {
        return provisioningRepository.findActiveOperator(
                        jwt.getIssuer().toString(), jwt.getSubject())
                .orElseThrow(() -> failure(HttpStatus.FORBIDDEN, "IDENTITY_NOT_ACTIVE",
                        "Caller must have an active Identity mapping"));
    }

    private void requireGrant(UUID userId, String permission, UUID branchId) {
        if (!userProvisioningRepository.hasGrant(userId, permission, branchId)) {
            throw failure(HttpStatus.FORBIDDEN, "GRANT_REQUIRED",
                    "Active grant " + permission + " on the requested branch is required");
        }
    }

    private ProvisioningException failure(HttpStatus status, String code, String message) {
        return new ProvisioningException(status, code, message);
    }
}
