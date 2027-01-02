package com.banking.platform.identityprovisioner.web;

import com.banking.platform.identityprovisioner.application.UserProvisioningService;
import com.banking.platform.identityprovisioner.domain.AssignableRoleVersionListResponse;
import com.banking.platform.identityprovisioner.domain.CreateUserProvisioningRequest;
import com.banking.platform.identityprovisioner.domain.UserProvisioningActivateRequest;
import com.banking.platform.identityprovisioner.domain.UserProvisioningApplyRequest;
import com.banking.platform.identityprovisioner.domain.UserProvisioningDecisionRequest;
import com.banking.platform.identityprovisioner.domain.UserProvisioningListResponse;
import com.banking.platform.identityprovisioner.domain.UserProvisioningResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * User Provisioning API — staff-assisted onboarding for retail customers.
 *
 * <p>All endpoints under {@code /internal/v1/user-provisioning} are internal only.
 * They must not be exposed directly to the Internet; access is controlled by
 * network policy and BFF/API gateway. Public self-registration lives in
 * {@link SelfRegistrationController} under {@code /v1/user-provisioning/self-registration}.
 *
 * <p>Authorization model:
 * <ul>
 *   <li>POST /requests — requires JWT (any authenticated user) + Identity grant
 *       {@code user-provisioning:request} scope {@code BRANCH} matching the request's branchId.
 *       Enforced inside the service, not via @PreAuthorize (grant is a business-level check).
 *   <li>GET /requests/** — same; requires {@code user-provisioning:read} or related grant.
 *   <li>GET /role-versions — requires {@code user-provisioning:read} or related grant;
 *       returns assignable PUBLISHED role versions with active permissions.
 *   <li>POST /requests/{id}/decisions — requires {@code user-provisioning:approve} grant.
 *   <li>POST /requests/{id}/apply — requires Keycloak client role {@code operator} AND
 *       active Identity mapping.
 *   <li>POST /requests/{id}/activate — same as apply.
 * </ul>
 */
@RestController
@RequestMapping("/internal/v1/user-provisioning")
public class UserProvisioningController {

    private final UserProvisioningService service;

    public UserProvisioningController(UserProvisioningService service) {
        this.service = service;
    }

    /**
     * Create a user provisioning request (teller/RM initiates onboarding).
     * No Keycloak user, Party, or mapping is created at this step.
     */
    @PostMapping("/requests")
    public ResponseEntity<UserProvisioningResponse> createRequest(
            @RequestBody CreateUserProvisioningRequest body,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request) {
        UserProvisioningResponse response = service.createRequest(
                body, jwt, idempotencyKey, correlationId(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * Get a single user provisioning request by ID.
     * Accessible to operator, approver (by client role) and branch staff with read grant.
     */
    @GetMapping("/requests/{requestId}")
    public UserProvisioningResponse getRequest(
            @PathVariable UUID requestId,
            @AuthenticationPrincipal Jwt jwt) {
        return service.getRequest(requestId, jwt);
    }

    /**
     * List user provisioning requests for a branch (paginated).
     */
    @GetMapping("/requests")
    public UserProvisioningListResponse listRequests(
            @RequestParam UUID branchId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal Jwt jwt) {
        return service.listRequests(branchId, status, page, size, jwt);
    }

    /**
     * List assignable published role versions whose permissions are all ACTIVE.
     */
    @GetMapping("/role-versions")
    public AssignableRoleVersionListResponse listAssignableRoleVersions(
            @RequestParam UUID branchId,
            @AuthenticationPrincipal Jwt jwt) {
        return service.listAssignableRoleVersions(branchId, jwt);
    }

    /**
     * Approve or reject a user provisioning request (branch manager / ops).
     * Maker-checker enforced: approver must differ from initiator.
     */
    @PostMapping("/requests/{requestId}/decisions")
    public UserProvisioningResponse decide(
            @PathVariable UUID requestId,
            @RequestBody UserProvisioningDecisionRequest body,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request) {
        return service.decide(
                requestId, body, jwt, idempotencyKey, correlationId(request));
    }

    /**
     * Cancel a pending request. Only its original maker may cancel it.
     */
    @PostMapping("/requests/{requestId}/cancel")
    public UserProvisioningResponse cancelRequest(
            @PathVariable UUID requestId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request) {
        return service.cancelRequest(requestId, jwt, idempotencyKey, correlationId(request));
    }

    /**
     * Apply an approved request: creates Party (if NEW_CUSTOMER), Keycloak user (disabled),
     * identity mapping, and optional role assignment.
     * Requires Keycloak client role {@code operator} and active Identity mapping.
     * Separation-of-duties: operator != initiator and != approver.
     */
    @PostMapping("/requests/{requestId}/apply")
    @PreAuthorize("hasAuthority('operator')")
    public UserProvisioningResponse apply(
            @PathVariable UUID requestId,
            @RequestBody(required = false) UserProvisioningApplyRequest body,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request) {
        return service.apply(
                requestId, body, jwt, idempotencyKey, correlationId(request));
    }

    /**
     * Activate an applied request: enables the Keycloak user (login becomes possible).
     * User still must change password on first login (UPDATE_PASSWORD retained).
     * Requires Keycloak client role {@code operator} and active Identity mapping.
     */
    @PostMapping("/requests/{requestId}/activate")
    @PreAuthorize("hasAuthority('operator')")
    public UserProvisioningResponse activate(
            @PathVariable UUID requestId,
            @RequestBody UserProvisioningActivateRequest body,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request) {
        return service.activate(
                requestId, body, jwt, idempotencyKey, correlationId(request));
    }

    private String correlationId(HttpServletRequest request) {
        String value = request.getHeader("X-Correlation-Id");
        if (value == null || value.isBlank()) value = request.getHeader("X-Correlation-ID");
        return value == null || value.isBlank() || value.length() > 128
                ? java.util.UUID.randomUUID().toString()
                : value.trim();
    }
}
