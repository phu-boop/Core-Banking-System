package com.banking.platform.identityprovisioner.web;

import com.banking.platform.identityprovisioner.application.SelfRegistrationService;
import com.banking.platform.identityprovisioner.application.UserProvisioningService;
import com.banking.platform.identityprovisioner.domain.CreateUserProvisioningRequest;
import com.banking.platform.identityprovisioner.domain.OtpVerificationRequest;
import com.banking.platform.identityprovisioner.domain.OtpVerificationResponse;
import com.banking.platform.identityprovisioner.domain.SelfRegistrationRequest;
import com.banking.platform.identityprovisioner.domain.SelfRegistrationResponse;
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
 * network policy and BFF/API gateway.
 *
 * <p>Authorization model:
 * <ul>
 *   <li>POST /requests — requires JWT (any authenticated user) + Identity grant
 *       {@code user-provisioning:request} scope {@code BRANCH} matching the request's branchId.
 *       Enforced inside the service, not via @PreAuthorize (grant is a business-level check).
 *   <li>GET /requests/** — same; requires {@code user-provisioning:read} or related grant.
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
    private final SelfRegistrationService selfRegistrationService;

    public UserProvisioningController(UserProvisioningService service,
                                       SelfRegistrationService selfRegistrationService) {
        this.service = service;
        this.selfRegistrationService = selfRegistrationService;
    }

    // ================================================================
    // SELF-REGISTRATION (public — no authentication required)
    // Bypasses staff maker-checker; uses OTP email verification instead.
    // ================================================================

    /**
     * Submit a self-registration request. No JWT required.
     * Sends a 6-digit OTP to the provided email address via Kafka → notification-service.
     * Does NOT create Keycloak user, Party, or mapping at this step.
     */
    @PostMapping("/self-registration")
    public ResponseEntity<SelfRegistrationResponse> register(
            @RequestBody SelfRegistrationRequest body,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest request) {
        String ip = extractClientIp(request);
        SelfRegistrationResponse response = selfRegistrationService.register(
                body, ip, idempotencyKey, correlationId(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * Verify the OTP sent to the registrant's email.
     * On success, runs the apply saga (creates Party, Keycloak user, mapping, role) and
     * activates the user immediately. No JWT required.
     */
    @PostMapping("/self-registration/{requestId}/verify-otp")
    public OtpVerificationResponse verifyOtp(
            @PathVariable UUID requestId,
            @RequestBody OtpVerificationRequest body,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest request) {
        return selfRegistrationService.verifyOtp(
                requestId, body, idempotencyKey, correlationId(request));
    }

    private static String extractClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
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
        // Note: spec says unify X-Correlation-Id vs X-Correlation-ID.
        // We read both for compatibility and prefer the lowercase-d variant
        // (matching the existing ProvisioningController convention).
        String value = request.getHeader("X-Correlation-ID");
        if (value == null || value.isBlank()) {
            value = request.getHeader("X-Correlation-Id");
        }
        return value == null || value.isBlank() || value.length() > 128
                ? java.util.UUID.randomUUID().toString()
                : value.trim();
    }
}
