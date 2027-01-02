package com.banking.platform.identityprovisioner.web;

import com.banking.platform.identityprovisioner.application.ProvisioningService;
import com.banking.platform.identityprovisioner.application.port.out.ProvisioningRepository.AssignmentSummary;
import com.banking.platform.identityprovisioner.domain.AssignableRoleVersionListResponse;
import com.banking.platform.identityprovisioner.domain.ProvisioningCommand;
import com.banking.platform.identityprovisioner.domain.ProvisioningPreview;
import com.banking.platform.identityprovisioner.domain.ProvisioningResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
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

@RestController
@RequestMapping("/internal/v1/provisioning")
public class ProvisioningController {
    private final ProvisioningService service;

    public ProvisioningController(ProvisioningService service) {
        this.service = service;
    }

    @PostMapping("/dry-runs")
    @PreAuthorize("hasAuthority('operator')")
    public ProvisioningPreview dryRun(
            @RequestBody ProvisioningCommand command,
            @AuthenticationPrincipal Jwt jwt) {
        return service.dryRun(command, jwt);
    }

    @PostMapping("/requests")
    @PreAuthorize("hasAuthority('operator')")
    public ResponseEntity<ProvisioningResponse> submit(
            @RequestBody ProvisioningCommand command,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request) {
        String correlationId = correlationId(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(
                service.submit(command, jwt, idempotencyKey, correlationId));
    }

    @GetMapping("/role-versions")
    @PreAuthorize("hasAnyAuthority('operator', 'approver')")
    public AssignableRoleVersionListResponse listAssignableRoleVersions(
            @AuthenticationPrincipal Jwt jwt) {
        return service.listAssignableRoleVersions(jwt);
    }

    @GetMapping("/assignments")
    @PreAuthorize("hasAnyAuthority('operator', 'approver')")
    public List<AssignmentSummary> listActiveAssignments(
            @RequestParam UUID userId,
            @AuthenticationPrincipal Jwt jwt) {
        return service.listActiveAssignments(userId, jwt);
    }

    @GetMapping("/requests")
    @PreAuthorize("hasAnyAuthority('operator', 'approver')")
    public ProvisioningService.ProvisioningRequestPage list(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal Jwt jwt) {
        return service.listRequests(status, page, size, jwt);
    }

    @GetMapping("/requests/{requestId}")
    @PreAuthorize("hasAnyAuthority('operator', 'approver')")
    public ProvisioningResponse get(
            @PathVariable UUID requestId,
            @AuthenticationPrincipal Jwt jwt) {
        return service.get(requestId, jwt);
    }

    @PostMapping("/requests/{requestId}/approve")
    @PreAuthorize("hasAuthority('approver')")
    public ProvisioningResponse approve(
            @PathVariable UUID requestId,
            @RequestBody HashRequest requestBody,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request) {
        return service.approve(
                requestId, requestBody == null ? null : requestBody.payloadHash(),
                jwt, correlationId(request));
    }

    @PostMapping("/requests/{requestId}/apply")
    @PreAuthorize("hasAuthority('operator')")
    public ProvisioningResponse apply(
            @PathVariable UUID requestId,
            @RequestBody HashRequest requestBody,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request) {
        return service.apply(
                requestId, requestBody == null ? null : requestBody.payloadHash(),
                jwt, correlationId(request));
    }

    private String correlationId(HttpServletRequest request) {
        String value = request.getHeader("X-Correlation-ID");
        return value == null || value.isBlank() || value.length() > 128
                ? UUID.randomUUID().toString()
                : value.trim();
    }

    public record HashRequest(String payloadHash) {}
}
