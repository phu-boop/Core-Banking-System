package com.banking.platform.identityprovisioner.web;

import com.banking.platform.identityprovisioner.application.SelfRegistrationService;
import com.banking.platform.identityprovisioner.config.SelfRegistrationProperties;
import com.banking.platform.identityprovisioner.domain.OtpVerificationRequest;
import com.banking.platform.identityprovisioner.domain.OtpVerificationResponse;
import com.banking.platform.identityprovisioner.domain.RegistrationStatusResponse;
import com.banking.platform.identityprovisioner.domain.ResendOtpResponse;
import com.banking.platform.identityprovisioner.domain.SelfRegistrationRequest;
import com.banking.platform.identityprovisioner.domain.SelfRegistrationResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public self-registration API — all endpoints are permitAll.
 * Customer identity is verified by the OTP email round-trip; no JWT required.
 */
@RestController
@RequestMapping("/v1/user-provisioning/self-registration")
public class SelfRegistrationController {

    private final SelfRegistrationService service;
    private final SelfRegistrationProperties props;

    public SelfRegistrationController(SelfRegistrationService service,
                                       SelfRegistrationProperties props) {
        this.service = service;
        this.props = props;
    }

    /** Create a registration request and trigger OTP delivery. */
    @PostMapping
    public ResponseEntity<SelfRegistrationResponse> register(
            @RequestBody SelfRegistrationRequest body,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest request) {
        SelfRegistrationResponse response = service.register(
                body, clientIp(request), idempotencyKey, correlationId(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /** Verify the OTP. On success runs the full provisioning saga and returns COMPLETED. */
    @PostMapping("/{requestId}/verify-otp")
    public OtpVerificationResponse verifyOtp(
            @PathVariable UUID requestId,
            @RequestBody OtpVerificationRequest body,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest request) {
        return service.verifyOtp(requestId, body, idempotencyKey, correlationId(request));
    }

    /** Request a new OTP (supersedes the previous one). */
    @PostMapping("/{requestId}/resend-otp")
    public ResendOtpResponse resendOtp(
            @PathVariable UUID requestId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest request) {
        return service.resendOtp(requestId, clientIp(request), idempotencyKey,
                correlationId(request));
    }

    /** Get registration status (masked fields only). */
    @GetMapping("/{requestId}/status")
    public RegistrationStatusResponse getStatus(@PathVariable UUID requestId) {
        return service.getStatus(requestId);
    }

    // ================================================================
    // HELPERS
    // ================================================================

    private String clientIp(HttpServletRequest request) {
        if (props.trustForwardedFor()) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded.split(",")[0].trim();
            }
        }
        return request.getRemoteAddr();
    }

    private static String correlationId(HttpServletRequest request) {
        String value = request.getHeader("X-Correlation-ID");
        if (value == null || value.isBlank()) value = request.getHeader("X-Correlation-Id");
        return value == null || value.isBlank() || value.length() > 128
                ? UUID.randomUUID().toString() : value.trim();
    }
}
