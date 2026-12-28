package com.banking.platform.identityprovisioner.web;

import com.banking.platform.identityprovisioner.application.SelfRegistrationService;
import com.banking.platform.identityprovisioner.domain.OtpVerificationRequest;
import com.banking.platform.identityprovisioner.domain.OtpVerificationResponse;
import com.banking.platform.identityprovisioner.domain.SelfRegistrationRequest;
import com.banking.platform.identityprovisioner.domain.SelfRegistrationResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public self-registration API (Phase 2 lite).
 *
 * <p>Unlike the staff-assisted workflow under {@code /internal/v1/user-provisioning},
 * these endpoints are unauthenticated (permitAll in the security configuration):
 * customer identity is verified by the OTP email round-trip instead of JWT +
 * branch grants, and maker-checker is replaced by OTP verification. Rate limiting
 * is applied per client IP. The provisioner remains a private workload: only the
 * internet-banking BFF should reach these paths over the internal network.
 */
@RestController
@RequestMapping("/v1/user-provisioning/self-registration")
public class SelfRegistrationController {

    private final SelfRegistrationService selfRegistrationService;

    public SelfRegistrationController(SelfRegistrationService selfRegistrationService) {
        this.selfRegistrationService = selfRegistrationService;
    }

    /**
     * Submit a self-registration request. No JWT required.
     * Sends a 6-digit OTP to the provided email via Kafka → notification-service.
     * Does NOT create Keycloak user, Party, or mapping at this step.
     */
    @PostMapping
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
     * Verify the OTP sent to the registrant's email. No JWT required.
     * On success runs the apply saga (Party, Keycloak user, mapping) and activates
     * the user immediately.
     */
    @PostMapping("/{requestId}/verify-otp")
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

    private String correlationId(HttpServletRequest request) {
        String value = request.getHeader("X-Correlation-ID");
        if (value == null || value.isBlank()) {
            value = request.getHeader("X-Correlation-Id");
        }
        return value == null || value.isBlank() || value.length() > 128
                ? UUID.randomUUID().toString()
                : value.trim();
    }
}
