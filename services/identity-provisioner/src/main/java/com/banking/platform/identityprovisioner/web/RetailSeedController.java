package com.banking.platform.identityprovisioner.web;

import com.banking.platform.identityprovisioner.application.port.out.AccountSeedClient.AccountSeedResult;
import com.banking.platform.identityprovisioner.application.RetailSeedService;
import com.banking.platform.identityprovisioner.domain.RetailSeedPrepareRequest;
import com.banking.platform.identityprovisioner.domain.RetailSeedResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/v1/retail-seeds")
@ConditionalOnProperty(prefix = "provisioner.retail-seed", name = "enabled", havingValue = "true")
public class RetailSeedController {
    private final RetailSeedService service;

    public RetailSeedController(RetailSeedService service) {
        this.service = service;
    }

    @PostMapping("/prepare")
    @PreAuthorize("hasAuthority('operator')")
    public ResponseEntity<RetailSeedResponse> prepare(
            @RequestBody RetailSeedPrepareRequest requestBody,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                service.prepare(requestBody, jwt, idempotencyKey, correlationId(request)));
    }

    @GetMapping("/{runId}")
    @PreAuthorize("hasAnyAuthority('operator', 'approver')")
    public RetailSeedResponse get(
            @PathVariable UUID runId,
            @AuthenticationPrincipal Jwt jwt) {
        return service.get(runId, jwt);
    }

    @PostMapping("/{runId}/complete")
    @PreAuthorize("hasAuthority('operator')")
    public RetailSeedResponse complete(
            @PathVariable UUID runId,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request) {
        return service.complete(runId, jwt, correlationId(request));
    }

    @PostMapping("/{runId}/secondary-account")
    @PreAuthorize("hasAuthority('operator')")
    public ResponseEntity<AccountSeedResult> createSecondaryAccount(
            @PathVariable UUID runId,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                service.createSecondaryAccount(runId, jwt, correlationId(request)));
    }

    private String correlationId(HttpServletRequest request) {
        String value = request.getHeader("X-Correlation-ID");
        return value == null || value.isBlank() || value.length() > 128
                ? UUID.randomUUID().toString()
                : value.trim();
    }
}
